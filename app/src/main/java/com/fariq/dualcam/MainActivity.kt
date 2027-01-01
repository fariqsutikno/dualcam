package com.fariq.dualcam

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.OrientationEventListener
import android.view.SurfaceHolder
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.fariq.dualcam.camera.CameraController
import com.fariq.dualcam.camera.buildDeviceReport
import com.fariq.dualcam.gl.RenderPipeline
import com.fariq.dualcam.photo.PhotoReport
import com.fariq.dualcam.photo.PhotoSaver
import com.fariq.dualcam.record.DualRecorder
import com.fariq.dualcam.record.RecordingSession
import com.fariq.dualcam.record.RecordingState
import com.fariq.dualcam.record.SaveReport
import com.fariq.dualcam.storage.MIN_FREE_TO_CONTINUE_BYTES
import com.fariq.dualcam.storage.MIN_FREE_TO_START_BYTES
import com.fariq.dualcam.storage.freeVideoBytes
import com.fariq.dualcam.storage.recoverPendingVideos
import com.fariq.dualcam.storage.remainingRecordingSeconds
import com.fariq.dualcam.ui.CameraScreen
import com.fariq.dualcam.ui.chooseCauseMessage
import com.fariq.dualcam.ui.choosePhotoMessage
import com.fariq.dualcam.ui.chooseSaveMessage
import com.fariq.dualcam.ui.formatDuration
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
    private var isTakingPhoto = false
    private lateinit var photoSaver: PhotoSaver
    private val statusUpdates = Handler(Looper.getMainLooper())
    private var lastFreeBytes = 0L
    private var totalBitrate = 0
    private lateinit var orientationListener: OrientationEventListener
    // Arah menurut sensor; baru diterapkan saat tidak merekam
    private var sensedHold = HoldOrientation.UPRIGHT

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        orientationListener = watchOrientation()
        screen = CameraScreen(this)
        setContentView(screen)
        session = createSession()
        photoSaver = PhotoSaver(applicationContext)
        camera = CameraController(
            this,
            onError = { message ->
                // Kamera yang error saat merekam: simpan dulu yang sudah ada
                session.stop()
                toast(message)
            },
            onReadyChanged = { isReady ->
                isCameraReady = isReady
                if (isReady) pipeline?.let { screen.showSource(it.sourceSize) }
                showRecordingState()
            },
            // Belum ada kontrol di layar yang memakainya
            onFeatures = {},
        )
        showRecordingState()
        screen.preview.holder.addCallback(this)
        screen.recordButton.setOnClickListener { toggleRecording() }
        screen.photoButton.setOnClickListener { takePhoto() }
        screen.reportButton.setOnClickListener { showDeviceReport() }
        if (!hasPermissions()) permissionRequest.launch(PERMISSIONS)
        recoverUnfinishedVideos()
    }

    private fun watchOrientation() = object : OrientationEventListener(this) {
        override fun onOrientationChanged(orientation: Int) {
            val next = nextHoldOrientation(sensedHold, orientation)
            if (next == sensedHold) return
            sensedHold = next
            applyHold()
        }
    }

    // Arah dibekukan dari STARTING sampai IDLE
    private fun applyHold() {
        if (session.state != RecordingState.IDLE) return
        pipeline?.hold = sensedHold
        screen.showHold(sensedHold)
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
                applyHold()
                showRecordingState()
                if (state == RecordingState.RECORDING) startStatusUpdates() else stopStatusUpdates()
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
        screen.photoButton.isEnabled = isCameraReady && !isTakingPhoto &&
            (state == RecordingState.IDLE || state == RecordingState.RECORDING)
        screen.reportButton.visibility = if (state == RecordingState.IDLE) View.VISIBLE else View.GONE
    }

    private fun startStatusUpdates() {
        val startedAtMs = SystemClock.elapsedRealtime()
        repeatEvery(DURATION_UPDATE_INTERVAL_MS) {
            showRecordingStatus((SystemClock.elapsedRealtime() - startedAtMs) / MS_PER_SECOND)
        }
        repeatEvery(STORAGE_CHECK_INTERVAL_MS, ::checkStorage)
        screen.recordingStatus.visibility = View.VISIBLE
    }

    private fun stopStatusUpdates() {
        statusUpdates.removeCallbacksAndMessages(null)
        screen.recordingStatus.visibility = View.GONE
    }

    private fun repeatEvery(intervalMs: Long, action: () -> Unit) {
        object : Runnable {
            override fun run() {
                action()
                statusUpdates.postDelayed(this, intervalMs)
            }
        }.run()
    }

    private fun showRecordingStatus(elapsedSeconds: Long) {
        screen.recordingStatus.text = getString(
            R.string.recording_status,
            formatDuration(elapsedSeconds),
            formatDuration(remainingRecordingSeconds(lastFreeBytes, totalBitrate)),
        )
    }

    // Di worker rekaman karena membaca penyimpanan; worker itu menganggur selama merekam
    private fun checkStorage() {
        recordingWorker.execute {
            val freeBytes = freeVideoBytes()
            runOnUiThread {
                if (session.state != RecordingState.RECORDING) return@runOnUiThread
                lastFreeBytes = freeBytes
                if (freeBytes < MIN_FREE_TO_CONTINUE_BYTES) {
                    // Toast antre, jadi hasil simpan tetap muncul sesudahnya
                    toast(getString(R.string.storage_full_stopped))
                    session.stop()
                }
            }
        }
    }

    // Toast terpisah untuk penyebab, karena toast dipotong dua baris
    private fun showSaveResult(report: SaveReport?, error: Throwable?) {
        toast(getString(chooseSaveMessage(report)))
        chooseCauseMessage(report, error)?.let { toast(getString(R.string.recording_error, getString(it))) }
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
        pipeline?.let { return it.resizePreview(width, height) }
        pipeline = RenderPipeline(holder.surface, width, height).also { it.hold = sensedHold }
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

    private fun toggleRecording() {
        if (session.state != RecordingState.IDLE) return session.stop()
        val currentPipeline = pipeline ?: return
        if (!hasPermissions()) return permissionRequest.launch(PERMISSIONS)
        lastFreeBytes = freeVideoBytes()
        if (lastFreeBytes < MIN_FREE_TO_START_BYTES) {
            return toast(getString(R.string.storage_too_low_to_record, MIN_FREE_TO_START_BYTES / BYTES_PER_MB))
        }
        totalBitrate = recordingBitrate(currentPipeline.sourceSize, currentPipeline.hold)
        recordingPipeline = currentPipeline
        session.start()
    }

    private fun takePhoto() {
        val currentPipeline = pipeline ?: return
        if (isTakingPhoto || !isCameraReady) return
        if (freeVideoBytes() < MIN_FREE_TO_CONTINUE_BYTES) {
            return toast(getString(R.string.storage_too_low_for_photo, MIN_FREE_TO_CONTINUE_BYTES / BYTES_PER_MB))
        }
        // Arah yang sama dengan kotak di layar; selama merekam ikut dibekukan
        val hold = currentPipeline.hold
        val takenAtMs = System.currentTimeMillis()
        isTakingPhoto = true
        showRecordingState()
        // Foto besar menghentikan aliran sebentar, jadi selama merekam diambil dari frame
        if (session.state == RecordingState.IDLE && camera.canTakeFullPhoto) {
            val sensorOrientation = camera.sensorOrientation
            camera.takePhoto(
                onJpeg = { photoSaver.saveJpeg(it, sensorOrientation, hold, takenAtMs, ::showPhotoResult) },
                onFailure = {
                    Log.e(LOG_TAG, "Foto gagal", it)
                    showPhotoResult(PhotoReport(isLandscapeSaved = false, isPortraitSaved = false))
                },
            )
        } else {
            currentPipeline.captureFrame(hold) { landscape, portrait ->
                photoSaver.saveFrames(landscape, portrait, takenAtMs, ::showPhotoResult)
            }
        }
    }

    private fun showPhotoResult(report: PhotoReport) {
        isTakingPhoto = false
        showRecordingState()
        toast(getString(choosePhotoMessage(report)))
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
        orientationListener.enable()
        startCamera()
    }

    override fun onPause() {
        session.stop()
        orientationListener.disable()
        super.onPause()
    }

    override fun onStop() {
        camera.stop()
        super.onStop()
    }

    override fun onDestroy() {
        statusUpdates.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // Context aplikasi, karena hasil rekaman bisa datang setelah activity hancur
    private fun toast(message: String) = Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()

    private companion object {
        const val LOG_TAG = "MainActivity"
        const val DURATION_UPDATE_INTERVAL_MS = 1_000L
        const val STORAGE_CHECK_INTERVAL_MS = 2_000L
        const val MS_PER_SECOND = 1_000L
        const val BYTES_PER_MB = 1_000_000L
        // Seumur aplikasi: pemulihan milik activity baru harus antre di belakang stop milik yang lama
        val recordingWorker = Executors.newSingleThreadExecutor()
        val PERMISSIONS = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    }
}
