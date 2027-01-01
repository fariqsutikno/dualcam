package com.fariq.dualcam.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.view.Surface
import com.fariq.dualcam.Config
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.R
import com.fariq.dualcam.gl.RenderPipeline
import java.util.concurrent.Executor

private const val PHOTO_BUFFER_COUNT = 2

/**
 * Membuka kamera belakang dan mengalirkan gambarnya ke pipeline. [start], [stop], dan callback
 * ada di thread utama; kamera sendiri hanya disentuh di thread kamera.
 */
class CameraController(
    private val context: Context,
    private val onError: (String) -> Unit,
    private val onReadyChanged: (isReady: Boolean) -> Unit,
) {
    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private val cameraHandler = Handler(cameraThread.looper)
    private val cameraExecutor = Executor { cameraHandler.post(it) }
    private var current: Connection? = null

    /** Aman dipanggil berulang untuk pipeline yang sama. */
    fun start(pipeline: RenderPipeline) {
        if (current?.pipeline === pipeline) return
        stop()
        val connection = Connection(pipeline).also { current = it }
        cameraHandler.post(connection::open)
    }

    fun stop() {
        current?.let { cameraHandler.post(it::close) }
        current = null
        onReadyChanged(false)
    }

    /** Satu kali buka kamera, dari openCamera sampai onClosed. */
    private inner class Connection(val pipeline: RenderPipeline) : CameraDevice.StateCallback() {
        private var device: CameraDevice? = null
        private var isClosing = false
        // Termasuk milik kombinasi yang ditolak; semua baru dilepas setelah kamera tertutup
        private val inputs = mutableListOf<Surface>()
        private val photoReaders = mutableListOf<ImageReader>()
        private var candidates: Iterator<SessionSizes> = emptyList<SessionSizes>().iterator()
        private var frameRate: Range<Int>? = null

        // Izin diperiksa pemanggil; kalau dicabut, SecurityException ditangkap guard
        @SuppressLint("MissingPermission")
        fun open() = guard {
            if (isClosing) return
            val id = findBackCamera() ?: return fail(context.getString(R.string.no_back_camera))
            readCapabilities(cameraManager.getCameraCharacteristics(id))
            cameraManager.openCamera(id, this, cameraHandler)
        }

        fun close() {
            isClosing = true
            device?.close()
        }

        override fun onOpened(camera: CameraDevice) {
            device = camera
            if (isClosing) camera.close() else configureNext(camera)
        }

        override fun onDisconnected(camera: CameraDevice) {
            fail(context.getString(R.string.camera_in_use))
            camera.close()
        }

        override fun onError(camera: CameraDevice, error: Int) {
            fail(
                when (error) {
                    ERROR_CAMERA_IN_USE, ERROR_MAX_CAMERAS_IN_USE -> context.getString(R.string.camera_in_use)
                    ERROR_CAMERA_DISABLED -> context.getString(R.string.camera_disabled)
                    else -> context.getString(R.string.camera_error, error)
                }
            )
            camera.close()
        }

        override fun onClosed(camera: CameraDevice) {
            inputs.forEach(pipeline::closeCameraInput)
            inputs.clear()
            photoReaders.forEach { it.close() }
            photoReaders.clear()
        }

        private fun findBackCamera() = cameraManager.cameraIdList.firstOrNull {
            cameraManager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_BACK
        }

        private fun readCapabilities(characteristics: CameraCharacteristics) {
            val map = checkNotNull(characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP))
            val streams = map.getOutputSizes(SurfaceTexture::class.java).orEmpty().map {
                StreamSize(PixelSize(it.width, it.height), map.getOutputMinFrameDuration(SurfaceTexture::class.java, it))
            }
            // Ukuran terbesar sering hanya ada di daftar kedua, karena kamera tidak sanggup 20 fps di sana
            val jpegSizes = listOf(
                map.getOutputSizes(ImageFormat.JPEG), map.getHighResolutionOutputSizes(ImageFormat.JPEG),
            ).flatMap { it.orEmpty().toList() }.map { PixelSize(it.width, it.height) }
            candidates = rankSessions(streams, jpegSizes).iterator()
            frameRate = Range(Config.FPS, Config.FPS).takeIf {
                it in characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES).orEmpty()
            }
        }

        private fun configureNext(camera: CameraDevice): Unit = guard {
            if (isClosing) return
            if (!candidates.hasNext()) {
                return fail(
                    context.getString(R.string.camera_setup_failed, context.getString(R.string.no_supported_session)),
                )
            }
            val sizes = candidates.next()
            val input = pipeline.openCameraInput(sizes.stream.width, sizes.stream.height) ?: return close()
            inputs += input
            val photoSurface = sizes.photo?.let {
                ImageReader.newInstance(it.width, it.height, ImageFormat.JPEG, PHOTO_BUFFER_COUNT)
                    .also(photoReaders::add).surface
            }
            val session = SessionConfiguration(
                SessionConfiguration.SESSION_REGULAR,
                listOfNotNull(input, photoSurface).map(::OutputConfiguration),
                cameraExecutor,
                watchSession(camera, input),
            )
            if (!mightSupport(camera, session)) return configureNext(camera)
            try {
                camera.createCaptureSession(session)
            } catch (e: IllegalArgumentException) {
                configureNext(camera)
            }
        }

        private fun mightSupport(camera: CameraDevice, session: SessionConfiguration) = try {
            camera.isSessionConfigurationSupported(session)
        } catch (e: UnsupportedOperationException) {
            true // HP tidak bisa ditanya; langsung dicoba saja
        }

        private fun watchSession(camera: CameraDevice, input: Surface) = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) = guard {
                if (isClosing) return
                val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                request.addTarget(input)
                frameRate?.let { request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                session.setRepeatingRequest(request.build(), null, cameraHandler)
                onMain { onReadyChanged(true) }
            }

            override fun onConfigureFailed(session: CameraCaptureSession) = configureNext(camera)
        }

        // Kabar dari koneksi yang sudah dihentikan atau diganti dibuang
        private fun onMain(action: () -> Unit) {
            context.mainExecutor.execute { if (current === this) action() }
        }

        // Lupakan koneksi supaya start berikutnya mencoba lagi
        private fun fail(message: String) {
            if (isClosing) return
            close()
            onMain {
                current = null
                onReadyChanged(false)
                onError(message)
            }
        }

        private inline fun guard(action: () -> Unit) {
            try {
                action()
            } catch (e: CameraAccessException) {
                fail(describeAccessError(e))
            } catch (e: Exception) {
                fail(context.getString(R.string.camera_setup_failed, e.message))
            }
        }

        private fun describeAccessError(e: CameraAccessException) = when (e.reason) {
            CameraAccessException.CAMERA_IN_USE, CameraAccessException.MAX_CAMERAS_IN_USE ->
                context.getString(R.string.camera_in_use)
            CameraAccessException.CAMERA_DISABLED -> context.getString(R.string.camera_disabled)
            else -> context.getString(R.string.camera_error, e.reason)
        }
    }

    private companion object {
        // Seumur aplikasi: penutupan milik activity lama antre sebelum pembukaan milik yang baru
        val cameraThread = HandlerThread("camera").apply { start() }
    }
}
