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
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import com.fariq.dualcam.Config
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.R
import com.fariq.dualcam.gl.RenderPipeline
import java.util.concurrent.Executor

private const val LOG_TAG = "CameraController"
private const val PHOTO_BUFFER_COUNT = 2
// Lama fokus dan ukur cahaya bertahan di titik ketukan
private const val FOCUS_RETURN_DELAY_MS = 5_000L
// Batas tunggu fokus sebelum cahaya tetap dikunci
private const val FOCUS_LOCK_TIMEOUT_MS = 2_000L
private const val FLASH_METERING_TIMEOUT_MS = 2_000L

/**
 * Membuka kamera belakang dan mengalirkan gambarnya ke pipeline. [start], [stop], dan callback
 * ada di thread utama; kamera sendiri hanya disentuh di thread kamera.
 */
class CameraController(
    private val context: Context,
    private val onError: (String) -> Unit,
    private val onReadyChanged: (isReady: Boolean) -> Unit,
    private val onFeatures: (CameraFeatures) -> Unit,
    private val onFpsRejected: () -> Unit,
) {
    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private val cameraHandler = Handler(cameraThread.looper)
    private val cameraExecutor = Executor { cameraHandler.post(it) }
    private var current: Connection? = null
    // Ditulis di thread utama, dibaca thread kamera saat menyusun request
    @Volatile private var settings = ShotSettings()

    /** Hanya berlaku untuk foto sensor penuh, bukan foto dari frame. */
    var flashMode: FlashMode
        get() = settings.flashMode
        set(mode) {
            settings = settings.copy(flashMode = mode)
        }

    val fps: FpsChoice get() = settings.fps
    private var isEconomyOn = false
    val manualExposure: ManualExposure? get() = settings.manualExposure
    val whiteBalance: WhiteBalance get() = settings.whiteBalance

    /** Nilai terakhir dari frame pratinjau; null kalau HP tidak melaporkannya. */
    @Volatile var measuredExposure: ManualExposure? = null
        private set
    @Volatile var measuredFocusDistance: Float? = null
        private set

    /** false juga saat kamera belum siap. */
    var canTakeFullPhoto = false
        private set

    /** Derajat searah jarum jam dari gambar mentah sensor ke HP berdiri. */
    var sensorOrientation = 0
        private set

    /** Aman dipanggil berulang untuk pipeline yang sama. */
    fun start(pipeline: RenderPipeline) {
        if (current?.pipeline === pipeline) return
        stop()
        val connection = Connection(pipeline, isEconomyOn).also { current = it }
        cameraHandler.post(connection::open)
    }

    fun stop() {
        current?.let {
            cameraHandler.post(it::close)
            turnOffTorch()
        }
        current = null
        canTakeFullPhoto = false
        onReadyChanged(false)
    }

    /** Ukuran sumber hanya bisa diganti dengan menutup lalu membuka kamera lagi. */
    fun setEconomy(isOn: Boolean) {
        if (isOn == isEconomyOn) return
        isEconomyOn = isOn
        val pipeline = current?.pipeline ?: return
        stop()
        start(pipeline)
    }

    /** Tepat satu dari kedua callback dipanggil, di thread utama. */
    fun takePhoto(onJpeg: (ByteArray) -> Unit, onFailure: (Throwable) -> Unit) {
        val connection = current ?: return onFailure(IllegalStateException("Kamera belum siap"))
        cameraHandler.post { connection.capturePhoto(PhotoRequest(onJpeg, onFailure)) }
    }

    fun setZoom(ratio: Float) = changeSettings(settings.copy(zoomRatio = ratio))

    fun setExposureStep(step: Int) = changeSettings(settings.copy(exposureStep = step))

    fun setTorch(isOn: Boolean) = changeSettings(settings.copy(isTorchOn = isOn))

    fun setFps(fps: FpsChoice) = changeSettings(settings.copy(fps = fps))

    /** null mengembalikan pencahayaan otomatis. */
    fun setManualExposure(exposure: ManualExposure?) = changeSettings(settings.copy(manualExposure = exposure))

    fun setWhiteBalance(whiteBalance: WhiteBalance) = changeSettings(settings.copy(whiteBalance = whiteBalance))

    /** null melepas fokus ke otomatis. */
    fun holdFocusDistance(distance: Float?) = changeSettings(settings.copy(heldFocusDistance = distance))

    /** [x] dan [y] 0..1 di preview. Kembali otomatis setelah beberapa detik. */
    fun focusAt(x: Float, y: Float) = postFocus(ViewPoint(x, y), shouldLock = false)

    /** Seperti [focusAt], tetapi bertahan sampai [releaseFocus] atau ketukan berikutnya. */
    fun lockFocusAt(x: Float, y: Float) = postFocus(ViewPoint(x, y), shouldLock = true)

    fun releaseFocus() {
        current?.let { cameraHandler.post(it::releaseFocus) }
    }

    private fun postFocus(point: ViewPoint, shouldLock: Boolean) {
        current?.let { cameraHandler.post { it.startFocus(point, shouldLock) } }
    }

    private fun changeSettings(changed: ShotSettings) {
        settings = changed
        val connection = current ?: return
        // Cubitan cepat cukup satu antrean; yang dikirim selalu nilai terbaru
        if (!cameraHandler.hasCallbacks(connection.refresh)) cameraHandler.post(connection.refresh)
    }

    private fun turnOffTorch() {
        settings = settings.copy(isTorchOn = false)
    }

    private class FocusGesture(val point: ViewPoint, val shouldLock: Boolean) {
        // Hasil sebelum frame pemicu masih milik pemindaian lama
        var triggerFrame = Long.MAX_VALUE
        var isExposureLocked = false
        var isExposureLeftAlone = false
    }

    private class FlashMetering(val photo: PhotoRequest, val flash: FlashMode) {
        var triggerFrame = Long.MAX_VALUE
        var isStillSent = false
    }

    private class PhotoRequest(val onJpeg: (ByteArray) -> Unit, val onFailure: (Throwable) -> Unit)

    /** Satu kali buka kamera, dari openCamera sampai onClosed. */
    private inner class Connection(
        val pipeline: RenderPipeline,
        private val isEconomy: Boolean,
    ) : CameraDevice.StateCallback() {
        private var device: CameraDevice? = null
        private var isClosing = false
        // Termasuk milik kombinasi yang ditolak; semua baru dilepas setelah kamera tertutup
        private val inputs = mutableListOf<Surface>()
        private val photoReaders = mutableListOf<ImageReader>()
        private var candidates: Iterator<SessionSizes> = emptyList<SessionSizes>().iterator()
        private var streamDurations = emptyMap<PixelSize, Long>()
        private var limits: CameraLimits? = null
        private var streamInput: Surface? = null
        private var streamSize = PixelSize(0, 0)
        private var focus: FocusGesture? = null
        private var flashMetering: FlashMetering? = null
        private var session: CameraCaptureSession? = null
        private var photoReader: ImageReader? = null
        private var pendingPhoto: PhotoRequest? = null
        private val photoTimeout = Runnable { failPhoto(IllegalStateException("Kamera tidak mengirim foto")) }
        private val focusReturn = Runnable { releaseFocus() }
        private val focusLockTimeout = Runnable { lockExposure() }
        private val flashMeteringTimeout = Runnable { captureMeteredPhoto() }
        val refresh = Runnable { refreshStream() }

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
            cameraHandler.removeCallbacks(focusReturn)
            cameraHandler.removeCallbacks(focusLockTimeout)
            failPhoto(IllegalStateException("Kamera ditutup"))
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
            candidates = rankSessions(streams, jpegSizes, isEconomy).iterator()
            streamDurations = streams.associate { it.size to it.minFrameDurationNs }
            limits = CameraLimits(characteristics)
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
            val reader = sizes.photo?.let {
                ImageReader.newInstance(it.width, it.height, ImageFormat.JPEG, PHOTO_BUFFER_COUNT)
                    .also(photoReaders::add)
            }
            val session = SessionConfiguration(
                SessionConfiguration.SESSION_REGULAR,
                listOfNotNull(input, reader?.surface).map(::OutputConfiguration),
                cameraExecutor,
                watchSession(camera, input, sizes.stream, reader),
            )
            // Kombinasi terakhir selalu dicoba, sebab jawaban sebagian HP tidak bisa dipercaya
            if (candidates.hasNext() && !mightSupport(camera, session)) return configureNext(camera)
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

        private fun watchSession(
            camera: CameraDevice,
            input: Surface,
            stream: PixelSize,
            reader: ImageReader?,
        ) = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) = guard {
                if (isClosing) return
                streamInput = input
                streamSize = stream
                this@Connection.session = session
                photoReader = reader
                startStream()
                val limits = checkNotNull(limits)
                onMain {
                    canTakeFullPhoto = reader != null
                    sensorOrientation = limits.sensorOrientation
                    val frameRates = selectableFps(limits.fixedFrameRates, streamDurations[stream] ?: 0)
                    onFeatures(limits.features.copy(frameRates = frameRates))
                    onReadyChanged(true)
                }
            }

            override fun onConfigureFailed(session: CameraCaptureSession) = configureNext(camera)
        }

        // Satu-satunya penyusun request, supaya zoom, EV, fokus, kunci, dan lampu tidak saling menimpa
        private fun buildRequest(
            template: Int,
            target: Surface,
            shot: ShotSettings = settings,
        ): CaptureRequest.Builder {
            val request = checkNotNull(device).createCaptureRequest(template)
            request.addTarget(target)
            checkNotNull(limits).applyTo(
                request,
                shot,
                streamSize,
                focus?.point,
                focus?.isExposureLocked == true,
                flashMetering?.flash ?: FlashMode.OFF,
            )
            return request
        }

        private fun buildStreamRequest(shot: ShotSettings = settings) =
            buildRequest(CameraDevice.TEMPLATE_RECORD, checkNotNull(streamInput), shot)
                .also { checkNotNull(limits).favorFrameRate(it) }

        private fun startStream() {
            try {
                repeatStream(settings)
            } catch (e: IllegalArgumentException) {
                val safest = FpsChoice(Config.DEFAULT_FPS)
                if (settings.fps == safest) throw e
                Log.w(LOG_TAG, "Kamera menolak ${settings.fps}", e)
                repeatStream(settings.copy(fps = safest))
                onMain(onFpsRejected)
            }
        }

        private fun repeatStream(shot: ShotSettings) {
            checkNotNull(session).setRepeatingRequest(buildStreamRequest(shot).build(), watchStream, cameraHandler)
        }

        // Perubahan kontrol yang ditolak tidak boleh menghentikan rekaman; kamera yang benar-benar
        // hilang dikabarkan lewat onDisconnected atau onError
        private fun refreshStream() {
            if (isClosing || session == null) return
            try {
                startStream()
            } catch (e: Exception) {
                Log.w(LOG_TAG, "Pengaturan kamera tidak terpasang", e)
            }
        }

        /** Satu request tambahan untuk memulai AF atau pengukuran flash. */
        private fun sendTrigger(key: CaptureRequest.Key<Int>, value: Int, onFrame: (Long) -> Unit) {
            val request = buildStreamRequest()
            request.set(key, value)
            val watchTrigger = object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult,
                ) = onFrame(result.frameNumber)
            }
            checkNotNull(session).capture(request.build(), watchTrigger, cameraHandler)
        }

        private val watchStream = object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(
                session: CameraCaptureSession,
                request: CaptureRequest,
                result: TotalCaptureResult,
            ) {
                keepMeasured(result)
                watchFocusLock(result)
                watchFlashMetering(result)
            }
        }

        private fun keepMeasured(result: CaptureResult) {
            val iso = result.get(CaptureResult.SENSOR_SENSITIVITY)
            val shutterNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
            if (iso != null && shutterNs != null) measuredExposure = ManualExposure(iso, shutterNs)
            result.get(CaptureResult.LENS_FOCUS_DISTANCE)?.let { measuredFocusDistance = it }
        }

        fun startFocus(point: ViewPoint, shouldLock: Boolean) {
            val limits = limits ?: return
            if (isClosing || session == null || !limits.features.canFocusOnPoint) return
            cameraHandler.removeCallbacks(focusReturn)
            cameraHandler.removeCallbacks(focusLockTimeout)
            val gesture = FocusGesture(point, shouldLock)
            focus = gesture
            refreshStream()
            if (limits.canAutoFocus) {
                try {
                    sendTrigger(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START) {
                        gesture.triggerFrame = it
                    }
                } catch (e: Exception) {
                    Log.w(LOG_TAG, "Fokus tidak bisa dimulai", e)
                }
            }
            if (shouldLock) {
                cameraHandler.postDelayed(focusLockTimeout, FOCUS_LOCK_TIMEOUT_MS)
            } else if (settings.heldFocusDistance == null) {
                // Selama fokus ditahan, hasil ketukan juga bertahan dan tidak kembali ke jarak lama
                cameraHandler.postDelayed(focusReturn, FOCUS_RETURN_DELAY_MS)
            }
        }

        fun releaseFocus() {
            cameraHandler.removeCallbacks(focusReturn)
            cameraHandler.removeCallbacks(focusLockTimeout)
            if (focus == null) return
            focus = null
            refreshStream()
        }

        private fun watchFocusLock(result: CaptureResult) {
            val gesture = focus ?: return
            if (!gesture.shouldLock || gesture.isExposureLocked || gesture.isExposureLeftAlone) return
            if (result.frameNumber < gesture.triggerFrame) return
            val state = result.get(CaptureResult.CONTROL_AF_STATE)
            if (state == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED ||
                state == CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED
            ) {
                lockExposure()
            }
        }

        private fun lockExposure() {
            cameraHandler.removeCallbacks(focusLockTimeout)
            val gesture = focus ?: return
            // Selama manual tidak ada AE yang dikunci; mengunci belakangan akan membekukan Auto
            if (settings.manualExposure != null) {
                gesture.isExposureLeftAlone = true
                return
            }
            gesture.isExposureLocked = true
            refreshStream()
        }

        // Kegagalan foto tidak lewat guard: kamera dan rekaman harus jalan terus
        fun capturePhoto(photo: PhotoRequest) {
            if (pendingPhoto != null) return deliver(photo, null, IllegalStateException("Foto lain belum selesai"))
            pendingPhoto = photo
            // Pengukuran flash butuh pencahayaan otomatis
            val flash = settings.flashMode.takeIf {
                limits?.features?.hasFlash == true && !settings.isTorchOn && settings.manualExposure == null
            } ?: FlashMode.OFF
            val meteringMs = if (flash == FlashMode.OFF) 0 else FLASH_METERING_TIMEOUT_MS
            cameraHandler.postDelayed(photoTimeout, Config.PHOTO_TIMEOUT_MS + meteringMs)
            try {
                check(!isClosing) { "Kamera ditutup" }
                checkNotNull(photoReader) { "Tanpa aliran foto" }
                if (flash == FlashMode.OFF) captureStill(photo) else meterForFlash(FlashMetering(photo, flash))
            } catch (e: Exception) {
                failPhoto(e)
            }
        }

        private fun meterForFlash(metering: FlashMetering) {
            flashMetering = metering
            startStream()
            sendTrigger(
                CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER,
                CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER_START,
            ) { metering.triggerFrame = it }
            cameraHandler.postDelayed(flashMeteringTimeout, FLASH_METERING_TIMEOUT_MS)
        }

        private fun watchFlashMetering(result: CaptureResult) {
            val metering = flashMetering ?: return
            if (metering.isStillSent || result.frameNumber < metering.triggerFrame) return
            when (result.get(CaptureResult.CONTROL_AE_STATE)) {
                null,
                CaptureResult.CONTROL_AE_STATE_CONVERGED,
                CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED,
                CaptureResult.CONTROL_AE_STATE_LOCKED,
                -> captureMeteredPhoto()
            }
        }

        private fun captureMeteredPhoto() {
            cameraHandler.removeCallbacks(flashMeteringTimeout)
            val metering = flashMetering ?: return
            metering.isStillSent = true
            try {
                captureStill(metering.photo)
            } catch (e: Exception) {
                failPhoto(e)
            }
        }

        private fun captureStill(photo: PhotoRequest) {
            val reader = checkNotNull(photoReader)
            // Sisa foto yang terlambat tidak boleh dikira hasil ketukan ini
            reader.acquireLatestImage()?.close()
            reader.setOnImageAvailableListener(::receivePhoto, cameraHandler)
            val request = buildRequest(CameraDevice.TEMPLATE_STILL_CAPTURE, reader.surface)
            // Diputar sendiri setelah dipotong, mengikuti cara HP dipegang
            request.set(CaptureRequest.JPEG_ORIENTATION, 0)
            request.set(CaptureRequest.JPEG_QUALITY, Config.JPEG_QUALITY.toByte())
            checkNotNull(session).capture(request.build(), watchPhotoFailure(photo), cameraHandler)
        }

        private fun watchPhotoFailure(photo: PhotoRequest) = object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureFailed(
                session: CameraCaptureSession,
                request: CaptureRequest,
                failure: CaptureFailure,
            ) {
                if (pendingPhoto === photo) failPhoto(IllegalStateException("Foto gagal diambil (${failure.reason})"))
            }
        }

        private fun receivePhoto(reader: ImageReader) {
            try {
                val jpeg = checkNotNull(reader.acquireNextImage()).use { image ->
                    val buffer = image.planes[0].buffer
                    ByteArray(buffer.remaining()).also(buffer::get)
                }
                finishPhoto(jpeg, null)
            } catch (e: Throwable) {
                // Termasuk OutOfMemoryError: foto tidak boleh menjatuhkan rekaman
                failPhoto(e)
            }
        }

        private fun failPhoto(error: Throwable) = finishPhoto(null, error)

        private fun finishPhoto(jpeg: ByteArray?, error: Throwable?) {
            val photo = pendingPhoto ?: return
            pendingPhoto = null
            cameraHandler.removeCallbacks(photoTimeout)
            cameraHandler.removeCallbacks(flashMeteringTimeout)
            if (flashMetering != null) {
                flashMetering = null
                refreshStream()
            }
            deliver(photo, jpeg, error)
        }

        // Foto yang sudah jadi tetap disimpan walau kameranya keburu ditutup
        private fun deliver(photo: PhotoRequest, jpeg: ByteArray?, error: Throwable?) {
            context.mainExecutor.execute {
                if (jpeg != null) {
                    photo.onJpeg(jpeg)
                } else {
                    photo.onFailure(error ?: IllegalStateException("Foto gagal tanpa keterangan"))
                }
            }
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
                turnOffTorch()
                canTakeFullPhoto = false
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
