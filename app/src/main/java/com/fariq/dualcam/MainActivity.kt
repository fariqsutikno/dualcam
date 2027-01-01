package com.fariq.dualcam

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Surface
import android.view.SurfaceHolder
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.fariq.dualcam.camera.CameraController
import com.fariq.dualcam.camera.buildDeviceReport
import com.fariq.dualcam.gl.RenderPipeline
import com.fariq.dualcam.record.DualRecorder
import com.fariq.dualcam.ui.CameraScreen
import kotlin.concurrent.thread

/** Menyambungkan tampilan, kamera, dan perekam. */
class MainActivity : Activity(), SurfaceHolder.Callback {
    private lateinit var screen: CameraScreen
    private lateinit var camera: CameraController
    private var pipeline: RenderPipeline? = null
    private var recorder: DualRecorder? = null

    // Putar 180 derajat antar landscape tidak memicu callback lain
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayChanged(displayId: Int) {
            if (recorder == null) pipeline?.flipped = isFlipped()
        }

        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, null)
        screen = CameraScreen(this)
        setContentView(screen)
        camera = CameraController(this) { message -> runOnUiThread { toast(message) } }
        screen.preview.holder.setFixedSize(1280, 720)
        screen.preview.holder.addCallback(this)
        screen.recordButton.setOnClickListener { toggleRecording() }
        screen.reportButton.setOnClickListener { showDeviceReport() }
        if (!hasPermissions()) requestPermissions(PERMISSIONS, 1)
    }

    private fun hasPermissions() =
        PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        if (hasPermissions()) openCamera() else toast("Izin kamera dan mikrofon diperlukan")
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (pipeline != null) return
        pipeline = RenderPipeline(holder.surface, width, height).also { it.flipped = isFlipped() }
        openCamera()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        stopRecording()
        camera.close()
        pipeline?.release()
        pipeline = null
    }

    private fun openCamera() {
        val target = pipeline?.cameraSurface ?: return
        if (hasPermissions()) camera.open(target)
    }

    private fun isFlipped(): Boolean {
        @Suppress("DEPRECATION")
        return windowManager.defaultDisplay.rotation == Surface.ROTATION_270
    }

    private fun toggleRecording() {
        if (recorder != null) return stopRecording()
        val currentPipeline = pipeline ?: return
        if (!hasPermissions()) return requestPermissions(PERMISSIONS, 1)
        // Arah dikunci saat mulai rekam
        currentPipeline.flipped = isFlipped()
        try {
            recorder = DualRecorder(this, currentPipeline).also { it.start() }
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
            screen.recordButton.setText(R.string.stop)
            screen.reportButton.visibility = View.GONE
        } catch (e: Exception) {
            stopRecording()
            toast("Gagal merekam: ${e.message}")
        }
    }

    private fun stopRecording() {
        val active = recorder ?: return
        recorder = null
        val saved = try { active.stop() } catch (e: Exception) { false }
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        screen.recordButton.setText(R.string.record)
        screen.reportButton.visibility = View.VISIBLE
        toast(if (saved) "Tersimpan di Movies/DualCam" else "Rekaman gagal disimpan")
    }

    private fun showDeviceReport() {
        // Cegah ketukan ganda selagi kemampuan HP dibaca
        screen.reportButton.isEnabled = false
        thread(name = "device-report") {
            val report = buildDeviceReport(this)
            runOnUiThread {
                screen.reportButton.isEnabled = true
                // Dialog tidak boleh menutupi tombol STOP kalau rekaman sudah dimulai
                if (isFinishing || isDestroyed || recorder != null) return@runOnUiThread
                AlertDialog.Builder(this)
                    .setTitle(R.string.device_report_title)
                    .setMessage(report)
                    .setPositiveButton(R.string.share) { _, _ -> shareText(report) }
                    .setNegativeButton(R.string.close, null)
                    .show()
            }
        }
    }

    private fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, null))
    }

    override fun onResume() {
        super.onResume()
        pipeline?.flipped = isFlipped()
        openCamera()
    }

    override fun onPause() {
        stopRecording()
        camera.close()
        super.onPause()
    }

    override fun onDestroy() {
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        camera.release()
        super.onDestroy()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private companion object {
        val PERMISSIONS = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    }
}
