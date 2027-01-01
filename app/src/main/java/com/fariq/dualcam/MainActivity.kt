package com.fariq.dualcam

import android.Manifest
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.OrientationEventListener
import android.view.SurfaceHolder
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import com.fariq.dualcam.camera.CameraController
import com.fariq.dualcam.camera.buildDeviceReport
import com.fariq.dualcam.gl.RenderPipeline
import com.fariq.dualcam.photo.PhotoBurst
import com.fariq.dualcam.photo.PhotoReport
import com.fariq.dualcam.photo.PhotoSaver
import com.fariq.dualcam.record.DualRecorder
import com.fariq.dualcam.record.EncoderRejected
import com.fariq.dualcam.record.MicrophoneWarmup
import com.fariq.dualcam.record.RecordingClock
import com.fariq.dualcam.record.RecordingSession
import com.fariq.dualcam.record.RecordingState
import com.fariq.dualcam.record.SaveReport
import com.fariq.dualcam.record.Standby
import com.fariq.dualcam.record.encodableFps
import com.fariq.dualcam.settings.CameraSettings
import com.fariq.dualcam.settings.ShootMode
import com.fariq.dualcam.settings.TimerChoice
import com.fariq.dualcam.storage.MIN_FREE_TO_CONTINUE_BYTES
import com.fariq.dualcam.storage.MIN_FREE_TO_START_BYTES
import com.fariq.dualcam.storage.findLastCapture
import com.fariq.dualcam.storage.freeVideoBytes
import com.fariq.dualcam.storage.recoverPendingVideos
import com.fariq.dualcam.storage.remainingRecordingSeconds
import com.fariq.dualcam.ui.CameraControls
import com.fariq.dualcam.ui.CameraScreen
import com.fariq.dualcam.ui.Countdown
import com.fariq.dualcam.ui.DISABLED_ALPHA
import com.fariq.dualcam.ui.Shutter
import com.fariq.dualcam.ui.chooseCauseMessage
import com.fariq.dualcam.ui.choosePhotoMessage
import com.fariq.dualcam.ui.chooseSaveMessage
import com.fariq.dualcam.ui.formatDuration
import com.fariq.dualcam.ui.isBatteryLow
import com.fariq.dualcam.ui.lowStorageMinutes
import com.fariq.dualcam.viewer.ViewerActivity
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** Menyambungkan tampilan, kamera, dan perekam. */
class MainActivity : ComponentActivity(), SurfaceHolder.Callback {
    private lateinit var screen: CameraScreen
    private lateinit var camera: CameraController
    private lateinit var controls: CameraControls
    private lateinit var countdown: Countdown
    // Hanya pencarian terbaru yang boleh mengisi gambar kecil
    private var thumbnailRequest = 0
    // Pesan di dalam layar hanya kalau layarnya terlihat
    private var isOnScreen = false
    private var pipeline: RenderPipeline? = null
    private lateinit var session: RecordingSession
    // Dibaca worker saat memulai; ditulis di thread utama sebelum session.start()
    private var recordingPipeline: RenderPipeline? = null
    private var recordingFps = Config.DEFAULT_FPS
    // Baru tiap REKAM, jadi rekaman selalu mulai tanpa jeda
    private var recordingClock = RecordingClock()
    private var recordingStartedNs = 0L
    private var hasThumbnail = false
    private lateinit var standby: Standby<StandbyTarget, DualRecorder>
    private val microphoneWarmup = MicrophoneWarmup(recordingWorker)
    private var isRecoveryDone = false
    private var isCameraReady = false
    private var isCapturingPhoto = false
    /** Sudah ditekan tetapi kedua filenya belum selesai disimpan. */
    private var unsavedPhotos = 0
    private lateinit var photoSaver: PhotoSaver
    private val burst = PhotoBurst()
    private val statusUpdates = Handler(Looper.getMainLooper())
    // Bitrate rekaman yang sedang berjalan
    private var totalBitrate = 0
    private lateinit var orientationListener: OrientationEventListener
    // Arah menurut sensor; baru diterapkan saat tidak merekam
    private var sensedHold = HoldOrientation.UPRIGHT

    private val durationUpdate = object : Runnable {
        override fun run() {
            showRecordingStatus()
            statusUpdates.postDelayed(this, DURATION_UPDATE_INTERVAL_MS)
        }
    }
    private val storageWatch = object : Runnable {
        override fun run() {
            checkStorage()
            statusUpdates.postDelayed(this, STORAGE_CHECK_INTERVAL_MS)
        }
    }
    private val sheetBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = controls.closeSheet()
    }
    private val batteryListener = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = showBattery(intent)
    }

    // Rekaman sengaja tidak dihentikan; pengguna yang memutuskan
    private val thermalListener = PowerManager.OnThermalStatusChangedListener { status ->
        screen.notices.showOverheating(status >= PowerManager.THERMAL_STATUS_SEVERE)
    }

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
        standby = createStandby()
        photoSaver = PhotoSaver(applicationContext)
        camera = CameraController(
            this,
            onError = { message ->
                // Kamera yang error saat merekam: simpan dulu yang sudah ada
                session.stop()
                tell(message)
            },
            onReadyChanged = { isReady ->
                isCameraReady = isReady
                if (isReady) {
                    pipeline?.let { screen.showSource(it.sourceSize) }
                } else {
                    countdown.cancel()
                    stopBurst()
                    controls.forgetCameraState()
                }
                showRecordingState()
            },
            onFeatures = { features ->
                val source = checkNotNull(pipeline).sourceSize
                controls.showFeatures(features.copy(frameRates = encodableFps(source, features.frameRates)))
            },
            onFpsRejected = { controls.replaceRejectedFps() },
        )
        countdown = createCountdown()
        controls = CameraControls(
            screen, camera, CameraSettings(this), ::tell, onStandbyTargetChanged = ::updateStandby,
            onStampChanged = { pipeline?.stamp = it },
            onSheetChanged = { sheetBack.isEnabled = it },
        ) { pipeline?.framePosition = it }
        onBackPressedDispatcher.addCallback(this, sheetBack)
        showRecordingState()
        screen.preview.holder.addCallback(this)
        screen.recordButton.setOnClickListener { pressShutter(Shutter.RECORD) }
        screen.photoButton.setOnClickListener { pressShutter(Shutter.PHOTO) }
        screen.photoButton.setOnLongClickListener { startBurst() }
        screen.photoButton.onReleased = ::stopBurst
        screen.thumbnail.setOnClickListener { openLastCapture() }
        screen.pauseButton.setOnClickListener { togglePause() }
        screen.sheet.settingsPanel.reportRow.setOnClickListener { showDeviceReport() }
        screen.sheet.settingsPanel.watermarkRow.setOnClickListener {
            // Rekaman tidak boleh mulai di balik dialog, karena tombol STOP tertutup
            countdown.cancel()
            controls.editWatermark()
        }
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
        updateStandby()
    }

    private fun createSession(): RecordingSession {
        val appContext = applicationContext
        return RecordingSession(
            worker = recordingWorker,
            main = mainExecutor,
            startRecording = { onFailure ->
                // Perekam siaga yang sehat tinggal dibuatkan file; selain itu mulai dari nol
                val prepared = standby.take()?.let { recorder ->
                    if (recorder.takeOver(onFailure)) recorder else null.also { recorder.stop() }
                }
                val recorder = prepared?.also { it.record() }
                    ?: DualRecorder(
                        appContext, checkNotNull(recordingPipeline), recordingFps, recordingClock, onFailure,
                    ).also {
                        it.record()
                        it.start()
                    }
                recorder::stop
            },
            onStateChanged = { state ->
                applyHold()
                controls.showRecording(state != RecordingState.IDLE)
                showRecordingState()
                if (state == RecordingState.RECORDING) startDurationUpdates() else stopDurationUpdates()
            },
            onFinished = { report, error ->
                showSaveResult(report, error)
                if (error is EncoderRejected) controls.fallBackFps()
                standby.retry()
                updateStandby()
            },
        )
    }

    /** Semua yang menentukan encoder siaga. */
    private data class StandbyTarget(
        val pipeline: RenderPipeline,
        val source: PixelSize,
        val hold: HoldOrientation,
        val fps: Int,
        // Rekaman mundur yang sudah tertahan tidak boleh memakai tanggal atau watermark yang lama
        val stamp: Stamp,
    )

    private fun createStandby(): Standby<StandbyTarget, DualRecorder> {
        val appContext = applicationContext
        return Standby(
            worker = recordingWorker,
            main = mainExecutor,
            schedule = { task, delayMs -> statusUpdates.postDelayed(task, delayMs) },
            unschedule = statusUpdates::removeCallbacks,
            startRecorder = { target, clock, onFailure ->
                DualRecorder(appContext, target.pipeline, target.fps, clock, onFailure).also { it.start() }
            },
            stopRecorder = { it.stop() },
            onRunningChanged = { screen.notices.showStandby(it) },
            onFailure = {
                Log.e(LOG_TAG, "Siaga gagal", it)
                if (it is EncoderRejected && controls.fallBackFps()) {
                    standby.retry()
                    updateStandby()
                } else {
                    tell(getString(R.string.pre_roll_unavailable))
                }
            },
        )
    }

    private fun updateStandby() {
        // Tetap terbuka selama merekam, supaya sistem juga tidak sibuk di akhir video
        microphoneWarmup.update(isOnScreen && hasPermissions() && controls.shootMode == ShootMode.VIDEO)
        val isWanted = controls.isPreRollOn && isOnScreen && hasPermissions() && isCameraReady &&
            isRecoveryDone && session.state == RecordingState.IDLE
        val target = pipeline?.takeIf { isWanted }
        standby.update(
            target?.let { StandbyTarget(it, it.sourceSize, it.hold, controls.fps, controls.stamp) },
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
                if (recoveredCount > 0) tell(getString(R.string.videos_recovered, recoveredCount))
                refreshThumbnail()
            }
        }
    }

    private fun showRecordingState() {
        // Rekaman masih bisa selesai setelah activity hancur; tampilannya sudah tidak dipakai
        if (isDestroyed) return
        val state = session.state
        val isRecording = state == RecordingState.RECORDING
        val counting = countdown.pending
        screen.recordButton.isRecording = isRecording
        screen.recordButton.contentDescription = getString(
            when {
                isRecording -> R.string.stop
                counting == Shutter.RECORD -> R.string.cancel_countdown
                else -> R.string.record
            }
        )
        // STOP tidak pernah ditahan hitung mundur
        screen.recordButton.isEnabled = isRecording || (counting != Shutter.PHOTO && canStartRecording())
        screen.photoButton.contentDescription = getString(
            if (counting == Shutter.PHOTO) R.string.cancel_countdown else R.string.take_photo
        )
        // Selama beruntun tombolnya sedang ditahan dan tidak boleh mati sendiri
        screen.photoButton.isEnabled = burst.isRunning || (counting != Shutter.RECORD && isCameraReady &&
            canQueuePhoto() && (state == RecordingState.IDLE || isRecording))
        // Membuka ulang kamera akan menggagalkan foto yang sedang diambil
        screen.sheet.settingsPanel.quality.isEnabled = !isCapturingPhoto && !burst.isRunning
        screen.thumbnail.isEnabled = state == RecordingState.IDLE
        screen.thumbnail.alpha = if (screen.thumbnail.isEnabled) 1f else DISABLED_ALPHA
        // Selama merekam tempat gambar kecil dipakai tombol jeda
        screen.thumbnail.visibility = if (hasThumbnail && !isRecording) View.VISIBLE else View.INVISIBLE
        screen.pauseButton.visibility = if (isRecording) View.VISIBLE else View.INVISIBLE
        val isPaused = recordingClock.isPaused
        screen.pauseButton.showIcon(if (isPaused) R.drawable.ic_play else R.drawable.ic_pause)
        screen.pauseButton.contentDescription = getString(if (isPaused) R.string.resume else R.string.pause)
        updateStandby()
    }

    private fun canStartRecording() = session.state == RecordingState.IDLE && isRecoveryDone && isCameraReady

    private fun createCountdown() = Countdown(
        schedule = { task, delayMs -> statusUpdates.postDelayed(task, delayMs) },
        unschedule = statusUpdates::removeCallbacks,
        onSecondsLeft = ::showBigNumber,
    )

    /** Hitung mundur atau hitungan foto beruntun; null menyembunyikannya. */
    private fun showBigNumber(number: Int?) {
        screen.countdownText.text = number?.toString()
        screen.countdownText.visibility = if (number == null) View.GONE else View.VISIBLE
        showRecordingState()
    }

    private fun pressShutter(shutter: Shutter) {
        if (shutter == Shutter.RECORD && session.state != RecordingState.IDLE) return session.stop()
        if (countdown.pending == shutter) return countdown.cancel()
        val action = if (shutter == Shutter.RECORD) ::startRecording else ::takePhoto
        val seconds = controls.timer.seconds
        if (seconds == 0) action() else countdown.start(shutter, seconds, action)
    }

    // Tombol volume menekan tombol layar, jadi keduanya selalu ditelan supaya volume tidak berubah
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val (shutter, button) = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> Shutter.PHOTO to screen.photoButton
            KeyEvent.KEYCODE_VOLUME_DOWN -> Shutter.RECORD to screen.recordButton
            else -> return super.onKeyDown(keyCode, event)
        }
        // Tekan tahan mengulang kejadiannya; hanya yang pertama dihitung
        if (event.repeatCount == 0 && button.isEnabled) pressShutter(shutter)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            super.onKeyUp(keyCode, event)

    private fun togglePause() {
        if (session.state != RecordingState.RECORDING) return
        val nowNs = System.nanoTime()
        if (recordingClock.isPaused) recordingClock.resume(nowNs) else recordingClock.pause(nowNs)
        showRecordingState()
        showRecordingStatus()
    }

    private fun startDurationUpdates() {
        recordingStartedNs = System.nanoTime()
        durationUpdate.run()
    }

    private fun stopDurationUpdates() {
        statusUpdates.removeCallbacks(durationUpdate)
        screen.notices.hideRecording()
    }

    private fun showRecordingStatus() {
        val nowNs = System.nanoTime()
        val elapsedNs = nowNs - recordingStartedNs - recordingClock.pausedNs(nowNs)
        val elapsed = formatDuration(elapsedNs / NS_PER_SECOND)
        val isPaused = recordingClock.isPaused
        screen.notices.showRecording(
            if (isPaused) getString(R.string.recording_paused, elapsed) else elapsed,
            isPaused,
        )
    }

    // Di worker rekaman karena membaca penyimpanan; worker itu menganggur selama merekam
    private fun checkStorage() {
        recordingWorker.execute {
            val freeBytes = freeVideoBytes()
            runOnUiThread {
                if (!isOnScreen) return@runOnUiThread
                showStorage(freeBytes)
                if (session.state == RecordingState.RECORDING && freeBytes < MIN_FREE_TO_CONTINUE_BYTES) {
                    // Pesan antre, jadi hasil simpan tetap muncul sesudahnya
                    tell(getString(R.string.storage_full_stopped))
                    session.stop()
                }
            }
        }
    }

    // Selagi menganggur, sisa rekam dihitung dengan setelan yang sekarang
    private fun showStorage(freeBytes: Long) {
        val bitrate = if (session.state == RecordingState.IDLE) {
            val current = pipeline ?: return
            recordingBitrate(current.sourceSize, current.hold, controls.fps)
        } else {
            totalBitrate
        }
        val minutesLeft = lowStorageMinutes(remainingRecordingSeconds(freeBytes, bitrate))
        screen.statusBar.showMemory(isLow = minutesLeft != null)
        screen.notices.showLowStorage(minutesLeft)
    }

    private fun showBattery(battery: Intent) {
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 0)
        if (scale <= 0) return
        val percent = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / scale
        val isLow = isBatteryLow(percent, isPluggedIn = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
        screen.statusBar.showBattery(percent, isLow)
        screen.notices.showLowBattery(percent.takeIf { isLow })
    }

    // Pesan terpisah untuk penyebab, karena toast dipotong dua baris
    private fun showSaveResult(report: SaveReport?, error: Throwable?) {
        tell(getString(chooseSaveMessage(report)))
        chooseCauseMessage(report, error)?.let { tell(getString(R.string.recording_error, getString(it))) }
        refreshThumbnail()
    }

    private fun refreshThumbnail() {
        val request = ++thumbnailRequest
        val appContext = applicationContext
        thread(name = "last-capture") {
            val found = findLastCapture(appContext, THUMBNAIL_SOURCE_PX)
            runOnUiThread {
                if (request != thumbnailRequest || isDestroyed) return@runOnUiThread
                screen.thumbnail.setImageBitmap(found?.thumbnail)
                hasThumbnail = found != null
                showRecordingState()
            }
        }
    }

    private fun openLastCapture() {
        // Membuka penampil menjeda activity, dan itu menghentikan rekaman
        if (session.state != RecordingState.IDLE) return
        startActivity(Intent(this, ViewerActivity::class.java))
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
        pipeline = RenderPipeline(holder.surface, width, height).also {
            it.hold = sensedHold
            it.framePosition = controls.framePosition
            it.stamp = controls.stamp
        }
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

    private fun startRecording() {
        if (!canStartRecording()) return
        val currentPipeline = pipeline ?: return
        if (!hasPermissions()) return permissionRequest.launch(PERMISSIONS)
        if (freeVideoBytes() < MIN_FREE_TO_START_BYTES) {
            return tell(getString(R.string.storage_too_low_to_record, MIN_FREE_TO_START_BYTES / BYTES_PER_MB))
        }
        recordingFps = controls.fps
        totalBitrate = recordingBitrate(currentPipeline.sourceSize, currentPipeline.hold, recordingFps)
        recordingPipeline = currentPipeline
        // Harus sebelum session.start(), yang membuat siaga tidak diinginkan lagi dan membuangnya
        recordingClock = standby.handOver() ?: RecordingClock()
        session.start()
    }

    private fun takePhoto() {
        val currentPipeline = pipeline ?: return
        if (burst.isRunning || !canQueuePhoto() || !isCameraReady || !checkPhotoSpace()) return
        screen.blink()
        // Foto besar menghentikan aliran sebentar, jadi selama merekam diambil dari frame
        if (session.state != RecordingState.IDLE || !camera.canTakeFullPhoto) return takeFramePhoto(currentPipeline)
        val shot = beginPhoto(currentPipeline)
        val sensorOrientation = camera.sensorOrientation
        camera.takePhoto(
            onJpeg = {
                photoSaver.saveJpeg(
                    it, sensorOrientation, shot.hold, shot.position, shot.takenAtMs, shot.stamp, ::showPhotoResult,
                )
                finishPhotoCapture()
            },
            onFailure = {
                Log.e(LOG_TAG, "Foto gagal", it)
                finishPhotoCapture()
                showPhotoResult(PhotoReport(isLandscapeSaved = false, isPortraitSaved = false))
            },
        )
    }

    private fun takeFramePhoto(source: RenderPipeline) {
        val shot = beginPhoto(source)
        val isRecording = session.state != RecordingState.IDLE
        source.captureFrame(shot.hold, shot.position) { landscape, portrait ->
            photoSaver.saveFrames(landscape, portrait, shot.takenAtMs, shot.stamp, isRecording, ::showPhotoResult)
            runOnUiThread(::finishPhotoCapture)
        }
    }

    /** Keadaan saat tombol ditekan, dipakai juga kalau fotonya baru jadi belakangan. */
    private class PhotoShot(
        val hold: HoldOrientation,
        val position: FramePosition,
        val takenAtMs: Long,
        val stamp: Stamp,
    )

    private fun beginPhoto(source: RenderPipeline): PhotoShot {
        isCapturingPhoto = true
        unsavedPhotos++
        showRecordingState()
        // Arah yang sama dengan kotak di layar; selama merekam ikut dibekukan
        return PhotoShot(source.hold, source.framePosition, System.currentTimeMillis(), controls.stamp)
    }

    private fun checkPhotoSpace(): Boolean {
        val hasSpace = freeVideoBytes() >= MIN_FREE_TO_CONTINUE_BYTES
        if (!hasSpace) tell(getString(R.string.storage_too_low_for_photo, MIN_FREE_TO_CONTINUE_BYTES / BYTES_PER_MB))
        return hasSpace
    }

    /** @return false supaya tahanan diperlakukan sebagai ketukan biasa. */
    private fun startBurst(): Boolean {
        // TalkBack menahan tanpa menekan tombolnya, jadi lepasnya tidak akan pernah datang
        val isHeld = screen.photoButton.isPressed
        if (!isHeld || controls.timer != TimerChoice.OFF || countdown.pending != null) return false
        burst.start()
        continueBurst()
        return true
    }

    // Dipanggil lagi tiap ada tempat di antrean, jadi secepat penyimpanan sanggup
    private fun continueBurst() {
        val currentPipeline = pipeline ?: return
        if (!burst.isRunning) return
        if (!burst.claimNext(canQueuePhoto() && isCameraReady)) {
            // Jatahnya bisa baru saja habis
            if (!burst.isRunning) showBigNumber(null)
            return
        }
        if (!checkPhotoSpace()) return stopBurst()
        showBigNumber(burst.takenCount)
        takeFramePhoto(currentPipeline)
    }

    private fun stopBurst() {
        if (!burst.isRunning) return
        burst.stop()
        showBigNumber(null)
    }

    private fun canQueuePhoto() = !isCapturingPhoto && unsavedPhotos < MAX_UNSAVED_PHOTOS

    // Tombol siap lagi begitu gambarnya di memori; menyimpan file bisa makan beberapa detik
    private fun finishPhotoCapture() {
        isCapturingPhoto = false
        showRecordingState()
        continueBurst()
    }

    private fun showPhotoResult(report: PhotoReport) {
        unsavedPhotos--
        // Yang berhasil cukup ditandai kedipan atau hitungan, dan gambar kecil
        if (!report.isLandscapeSaved || !report.isPortraitSaved) {
            stopBurst()
            tell(getString(choosePhotoMessage(report)))
        }
        showRecordingState()
        continueBurst()
        // Sekali saja setelah antrean habis, bukan di tiap pasang foto beruntun
        if (unsavedPhotos == 0) refreshThumbnail()
    }

    private fun showDeviceReport() {
        // Rekaman tidak boleh mulai di balik dialog, karena tombol STOP tertutup
        countdown.cancel()
        // Cegah ketukan ganda selagi kemampuan HP dibaca
        screen.sheet.settingsPanel.reportRow.isEnabled = false
        thread(name = "device-report") {
            val report = buildDeviceReport(this)
            runOnUiThread {
                screen.sheet.settingsPanel.reportRow.isEnabled = true
                // Dialog tidak boleh menutupi tombol STOP kalau rekaman sudah dimulai
                if (isFinishing || isDestroyed || session.state != RecordingState.IDLE) return@runOnUiThread
                // Hitung mundur bisa dimulai selagi laporan disusun
                countdown.cancel()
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

    // Baterai hanya didengarkan selama layar terlihat; keadaan sekarang langsung dikirim
    override fun onStart() {
        super.onStart()
        registerReceiver(batteryListener, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    override fun onResume() {
        super.onResume()
        isOnScreen = true
        standby.retry()
        updateStandby()
        orientationListener.enable()
        // Status saat ini langsung dikabarkan begitu didaftarkan
        getSystemService(PowerManager::class.java).addThermalStatusListener(thermalListener)
        startCamera()
        refreshThumbnail()
        storageWatch.run()
    }

    // Di layar terbagi, kamera yang direbut aplikasi lain kembali tanpa onResume
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && isOnScreen) startCamera()
    }

    override fun onPause() {
        isOnScreen = false
        countdown.cancel()
        // Yang sudah diambil tetap disimpan
        stopBurst()
        screen.notices.takePending().forEach(::toast)
        session.stop()
        updateStandby()
        statusUpdates.removeCallbacks(storageWatch)
        orientationListener.disable()
        getSystemService(PowerManager::class.java).removeThermalStatusListener(thermalListener)
        super.onPause()
    }

    override fun onStop() {
        camera.stop()
        unregisterReceiver(batteryListener)
        super.onStop()
    }

    override fun onDestroy() {
        statusUpdates.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun tell(message: String) = if (isOnScreen) screen.notices.show(message) else toast(message)

    // Context aplikasi, karena hasil rekaman bisa datang setelah activity hancur
    private fun toast(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
    }

    private companion object {
        const val LOG_TAG = "MainActivity"
        // Satu pasang foto dari frame memakai sekitar 23 MB sampai tersimpan
        const val MAX_UNSAVED_PHOTOS = 4
        // Lebih rapat dari satu detik: setelah jeda pergantian detik tidak lagi pas dengan detaknya
        const val DURATION_UPDATE_INTERVAL_MS = 250L
        const val STORAGE_CHECK_INTERVAL_MS = 2_000L
        const val NS_PER_SECOND = 1_000_000_000L
        const val BYTES_PER_MB = 1_000_000L
        const val THUMBNAIL_SOURCE_PX = 256
        // Seumur aplikasi: pemulihan milik activity baru harus antre di belakang stop milik yang lama
        val recordingWorker = Executors.newSingleThreadExecutor()
        val PERMISSIONS = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    }
}
