package com.fariq.dualcam

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Surface
import android.view.SurfaceHolder
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.fariq.dualcam.camera.CameraController
import com.fariq.dualcam.camera.buildDeviceReport
import com.fariq.dualcam.gl.RenderPipeline
import com.fariq.dualcam.record.DualRecorder
import com.fariq.dualcam.record.RecordingSession
import com.fariq.dualcam.record.RecordingState
import com.fariq.dualcam.record.SaveReport
import com.fariq.dualcam.storage.recoverPendingVideos
import com.fariq.dualcam.ui.CameraScreen
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** Menyambungkan tampilan, kamera, dan perekam. */
class MainActivity : ComponentActivity(), SurfaceHolder.Callback {
    private lateinit var screen: CameraScreen
    private lateinit var camera: CameraController
    private var pipeline: RenderPipeline? = null
    private lateinit var session: RecordingSession
    // Dibaca worker saat memulai; ditulis di thread utama sebelum session.start()
    private var recordingPipeline: RenderPipeline? = null
    private var isRecoveryDone = false
    private var isCameraReady = false

    private val permissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val denied = grants.filterValues { !it }.keys
            when {
                denied.isEmpty() -> startCamera()
                // Sistem tidak akan bertanya lagi; satu-satunya jalan lewat Pengaturan
                denied.any { !shouldShowRequestPermissionRationale(it) } -> showSettingsDialog()
                else -> toast(getString(R.string.permission_needed))
            }
        }

    // Putar 180 derajat antar landscape tidak memicu callback lain
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayChanged(displayId: Int) {
            if (session.state == RecordingState.IDLE) pipeline?.flipped = isFlipped()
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
        session = createSession()
        camera = CameraController(
            this,
            onError = { message ->
                // Kamera yang error saat merekam: simpan dulu yang sudah ada
                session.stop()
                toast(message)
            },
            onReadyChanged = { isReady ->
                isCameraReady = isReady
                showRecordingState()
            },
        )
        showRecordingState()
        screen.preview.holder.setFixedSize(1280, 720)
        screen.preview.holder.addCallback(this)
        screen.recordButton.setOnClickListener { toggleRecording() }
        screen.reportButton.setOnClickListener { showDeviceReport() }
        if (!hasPermissions()) permissionRequest.launch(PERMISSIONS)
        recoverUnfinishedVideos()
    }

    private fun createSession(): RecordingSession {
        val appContext = applicationContext
        return RecordingSession(
            worker = recordingWorker,
            main = mainExecutor,
            startRecording = { onFailure ->
                val recorder = DualRecorder(appContext, checkNotNull(recordingPipeline), onFailure)
                recorder.start()
                recorder::stop
            },
            onStateChanged = { state ->
                if (state == RecordingState.STARTING) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
                } else if (state == RecordingState.IDLE) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    pipeline?.flipped = isFlipped()
                }
                showRecordingState()
            },
            onFinished = ::showSaveResult,
        )
    }

    // Antre di worker yang sama dengan rekaman, supaya file yang sedang direkam tidak ikut dipulihkan
    private fun recoverUnfinishedVideos() {
        val appContext = applicationContext
        recordingWorker.execute {
            val recoveredCount = recoverPendingVideos(appContext)
            runOnUiThread {
                isRecoveryDone = true
                showRecordingState()
                if (recoveredCount > 0) toast(getString(R.string.videos_recovered, recoveredCount))
            }
        }
    }

    private fun showRecordingState() {
        // Rekaman masih bisa selesai setelah activity hancur; tampilannya sudah tidak dipakai
        if (isDestroyed) return
        val state = session.state
        screen.recordButton.setText(if (state == RecordingState.RECORDING) R.string.stop else R.string.record)
        screen.recordButton.isEnabled = state == RecordingState.RECORDING ||
            (state == RecordingState.IDLE && isRecoveryDone && isCameraReady)
        screen.reportButton.visibility = if (state == RecordingState.IDLE) View.VISIBLE else View.GONE
    }

    // Toast terpisah untuk penyebab, karena toast dipotong dua baris
    private fun showSaveResult(report: SaveReport?, error: Throwable?) {
        val isLandscapeSaved = report?.landscapeSaved == true
        val isPortraitSaved = report?.portraitSaved == true
        toast(
            getString(
                when {
                    isLandscapeSaved && isPortraitSaved -> R.string.both_saved
                    isLandscapeSaved -> R.string.only_landscape_saved
                    isPortraitSaved -> R.string.only_portrait_saved
                    else -> R.string.recording_not_saved
                },
            ),
        )
        if (error != null) toast(getString(R.string.recording_error, error.message ?: error.javaClass.simpleName))
    }

    private fun hasPermissions() =
        PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun showSettingsDialog() {
        val settings = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null),
        )
        AlertDialog.Builder(this)
            .setMessage(R.string.permission_blocked)
            .setPositiveButton(R.string.open_settings) { _, _ -> startActivity(settings) }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (pipeline != null) return
        pipeline = RenderPipeline(holder.surface, width, height).also { it.flipped = isFlipped() }
        startCamera()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        session.stop()
        camera.stop()
        pipeline?.release()
        pipeline = null
    }

    private fun startCamera() {
        val target = pipeline ?: return
        if (hasPermissions()) camera.start(target)
    }

    private fun isFlipped(): Boolean {
        @Suppress("DEPRECATION")
        return windowManager.defaultDisplay.rotation == Surface.ROTATION_270
    }

    private fun toggleRecording() {
        if (session.state != RecordingState.IDLE) return session.stop()
        val currentPipeline = pipeline ?: return
        if (!hasPermissions()) return permissionRequest.launch(PERMISSIONS)
        // Arah dikunci saat mulai rekam
        currentPipeline.flipped = isFlipped()
        recordingPipeline = currentPipeline
        session.start()
    }

    private fun showDeviceReport() {
        // Cegah ketukan ganda selagi kemampuan HP dibaca
        screen.reportButton.isEnabled = false
        thread(name = "device-report") {
            val report = buildDeviceReport(this)
            runOnUiThread {
                screen.reportButton.isEnabled = true
                // Dialog tidak boleh menutupi tombol STOP kalau rekaman sudah dimulai
                if (isFinishing || isDestroyed || session.state != RecordingState.IDLE) return@runOnUiThread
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
        startCamera()
    }

    override fun onPause() {
        session.stop()
        super.onPause()
    }

    override fun onDestroy() {
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        super.onDestroy()
    }

    // Context aplikasi, karena hasil rekaman bisa datang setelah activity hancur
    private fun toast(message: String) = Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()

    private companion object {
        // Seumur aplikasi: pemulihan milik activity baru harus antre di belakang stop milik yang lama
        val recordingWorker = Executors.newSingleThreadExecutor()
        val PERMISSIONS = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    }
}
