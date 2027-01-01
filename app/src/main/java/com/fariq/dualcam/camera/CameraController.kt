package com.fariq.dualcam.camera

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.view.Surface
import com.fariq.dualcam.Config

/** Membuka kamera belakang dan mengalirkan gambarnya ke satu Surface. */
class CameraController(context: Context, private val report: (String) -> Unit) {
    private val manager = context.getSystemService(CameraManager::class.java)
    private val thread = HandlerThread("camera").apply { start() }
    private val handler = Handler(thread.looper)
    private var device: CameraDevice? = null
    private var generation = 0

    @SuppressLint("MissingPermission") // izin sudah dicek di MainActivity
    fun open(target: Surface) {
        val current = ++generation
        try {
            val id = manager.cameraIdList.first {
                manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            }
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (current != generation) return camera.close()
                    device = camera
                    startPreview(camera, target)
                }

                override fun onDisconnected(camera: CameraDevice) = camera.close()

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    report("Kamera error ($error)")
                }
            }, handler)
        } catch (e: Exception) {
            report("Gagal membuka kamera: ${e.message}")
        }
    }

    private fun startPreview(camera: CameraDevice, target: Surface) {
        try {
            val callback = object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    try {
                        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                            addTarget(target)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                            set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(Config.FPS, Config.FPS))
                        }
                        session.setRepeatingRequest(request.build(), null, handler)
                    } catch (e: Exception) {
                        report("Gagal memulai preview: ${e.message}")
                    }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) =
                    report("Konfigurasi kamera tidak didukung")
            }
            camera.createCaptureSession(
                SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    listOf(OutputConfiguration(target)),
                    { handler.post(it) },
                    callback,
                )
            )
        } catch (e: Exception) {
            report("Gagal menyiapkan kamera: ${e.message}")
        }
    }

    fun close() {
        generation++
        handler.post {
            device?.close()
            device = null
        }
    }

    fun release() {
        close()
        thread.quitSafely()
    }
}
