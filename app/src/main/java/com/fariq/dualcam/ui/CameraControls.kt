package com.fariq.dualcam.ui

import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.Switch
import com.fariq.dualcam.Config
import com.fariq.dualcam.FramePosition
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.R
import com.fariq.dualcam.Stamp
import com.fariq.dualcam.camera.CameraController
import com.fariq.dualcam.camera.CameraFeatures
import com.fariq.dualcam.camera.FlashMode
import com.fariq.dualcam.camera.FpsChoice
import com.fariq.dualcam.dragFrames
import com.fariq.dualcam.settings.CameraSettings
import com.fariq.dualcam.settings.ShootMode
import com.fariq.dualcam.settings.TimerChoice

// Peringatan cukup sekali per aplikasi dibuka, bukan per activity
private var isFlashWarningShown = false
private const val CENTER_SNAP_DP = 8
private const val CENTRE = 0.5f

/** Menyambungkan tombol flash, timer, mode, lembar Atur dan Pengaturan, zoom, fokus, dan geser area. */
class CameraControls(
    private val screen: CameraScreen,
    private val camera: CameraController,
    private val settings: CameraSettings,
    private val showMessage: (String) -> Unit,
    private val onStandbyTargetChanged: () -> Unit,
    private val onStampChanged: (Stamp) -> Unit,
    private val onSheetChanged: (isOpen: Boolean) -> Unit,
    private val onFramesMoved: (FramePosition) -> Unit,
) {
    private val context = screen.context
    private var features: CameraFeatures? = null
    private var isBusyRecording = false
    private var isTorchOn = false
    private var zoomRatio = 1f
    private var isFocusLocked = false
    // Mode Kereta di HP tanpa jarak fokus: yang menahan lensa hanya kunci fokus biasa
    private var isTrainFocusByLock = false
    private var openSheet: SheetPage? = null
    private val panel = screen.sheet.exposurePanel
    private val settingsPanel = screen.sheet.settingsPanel
    private var dragStart = FramePosition()
    private var isHorizontalDrag = false
    private val manualControls = ManualControls(
        panel, camera, showMessage, onTrainModeChanged = ::holdTrainFocus, onChanged = { render() },
    )

    /** Bertahan selama activity hidup; kembali ke tengah saat aplikasi dibuka ulang. */
    var framePosition = FramePosition()
        private set

    val timer: TimerChoice get() = settings.timer
    val shootMode: ShootMode get() = settings.shootMode
    val isPreRollOn: Boolean get() = settings.isPreRollOn
    /** Yang dicetak ke foto dan video. */
    val stamp: Stamp get() = Stamp(settings.isTimestampOn, settings.watermarkText, settings.watermarkCorner)
    val fps: Int get() = settings.fps.encoderFps

    init {
        camera.setFps(settings.fps)
        camera.setEconomy(settings.isEconomyOn)
        screen.flashButton.setOnClickListener { toggleFlash() }
        screen.timerButton.setOnClickListener {
            settings.timer = TimerChoice.entries[(settings.timer.ordinal + 1) % TimerChoice.entries.size]
            render()
        }
        screen.adjustButton.setOnClickListener { toggleSheet(SheetPage.ADJUST) }
        screen.settingsButton.setOnClickListener { toggleSheet(SheetPage.SETTINGS) }
        screen.sheetScrim.setOnClickListener { closeSheet() }
        screen.modes.onPicked = {
            settings.shootMode = it
            render()
            onStandbyTargetChanged()
        }
        watchSettings()
        screen.zoomPill.onZoomPicked = ::setZoom
        screen.guide.watchPreviewGestures(
            onTap = ::tapFocus,
            onLongPress = ::lockFocus,
            onPinch = { setZoom(zoomRatio * it) },
            onDragStart = {
                dragStart = framePosition
                isHorizontalDrag = it
            },
            onDrag = ::dragTo,
        )
        panel.centerRow.setOnClickListener { moveFrames(FramePosition()) }
        screen.guide.onCenterRequested = { moveFrames(FramePosition()) }
        render()
    }

    private fun watchSettings() {
        settingsPanel.fps.onPicked = ::applyFps
        settingsPanel.quality.onPicked = {
            settings.isEconomyOn = it
            camera.setEconomy(it)
            render()
        }
        settingsPanel.preRollSwitch.bind(settings.isPreRollOn) {
            settings.isPreRollOn = it
            onStandbyTargetChanged()
        }
        settingsPanel.gridSwitch.bind(settings.isGridOn) {
            settings.isGridOn = it
            render()
        }
        settingsPanel.timestampSwitch.bind(settings.isTimestampOn) {
            settings.isTimestampOn = it
            applyStamp()
        }
    }

    private fun applyStamp() {
        onStampChanged(stamp)
        onStandbyTargetChanged()
    }

    fun editWatermark() {
        showWatermarkDialog(context, settings.watermarkText, settings.watermarkCorner) { text, corner ->
            settings.watermarkText = text
            settings.watermarkCorner = corner
            applyStamp()
            render()
        }
    }

    private fun Switch.bind(isOnNow: Boolean, save: (Boolean) -> Unit) {
        isChecked = isOnNow
        setOnCheckedChangeListener { _, isOn -> save(isOn) }
    }

    private fun toggleSheet(page: SheetPage) {
        openSheet = page.takeIf { it != openSheet }
        render()
    }

    fun closeSheet() {
        openSheet = null
        render()
    }

    fun showFeatures(newFeatures: CameraFeatures) {
        features = newFeatures
        screen.zoomPill.showRange(newFeatures.zoomRange)
        setZoom(zoomRatio)
        manualControls.showFeatures(newFeatures)
        // Pilihan tersimpan bisa berasal dari sebelum kamera atau encoder berubah
        settings.fps.fixedFps?.let { if (it !in newFeatures.frameRates) fallBackFps() }
        // Kunci fokus hilang saat kamera ditutup, sedangkan Mode Kereta bertahan
        if (manualControls.isTrainMode && isTrainFocusByLock) lockFocus(CENTRE, CENTRE)
        render()
    }

    /** Encoder menolak fps terpilih. @return false kalau encodernya memang sudah di bawaan. */
    fun fallBackFps(): Boolean {
        if (settings.fps.encoderFps == Config.DEFAULT_FPS) return false
        replaceRejectedFps()
        return true
    }

    /** Angka yang ditolak kembali ke Auto; Auto yang ditolak kamera kembali ke 30 tetap. */
    fun replaceRejectedFps() {
        val rejected = settings.fps
        val fallback = if (rejected == FpsChoice.AUTO) FpsChoice(Config.DEFAULT_FPS) else FpsChoice.AUTO
        applyFps(fallback)
        showMessage(
            context.getString(R.string.fps_unavailable, context.describeFps(rejected), context.describeFps(fallback)),
        )
    }

    private fun applyFps(fps: FpsChoice) {
        settings.fps = fps
        camera.setFps(fps)
        manualControls.limitShutterToFrame()
        render()
        onStandbyTargetChanged()
    }

    /** Kamera tertutup: lampu dan kunci tidak bertahan. */
    fun forgetCameraState() {
        isTorchOn = false
        releaseLock()
        screen.guide.hideFocus()
        render()
    }

    fun showRecording(isRecording: Boolean) {
        // Lampu hanya milik rekaman; tidak boleh tertinggal menyala
        if (!isRecording && isTorchOn) {
            isTorchOn = false
            camera.setTorch(false)
        }
        isBusyRecording = isRecording
        // Isi Pengaturan tidak boleh berubah di tengah rekaman
        if (isRecording && openSheet == SheetPage.SETTINGS) openSheet = null
        render()
    }

    private fun toggleFlash() {
        val isTurningOn = if (isBusyRecording) {
            isTorchOn = !isTorchOn
            camera.setTorch(isTorchOn)
            isTorchOn
        } else {
            camera.flashMode = FlashMode.entries[(camera.flashMode.ordinal + 1) % FlashMode.entries.size]
            camera.flashMode != FlashMode.OFF
        }
        if (isTurningOn && !isFlashWarningShown) {
            isFlashWarningShown = true
            showMessage(context.getString(R.string.flash_warning))
        }
        render()
    }

    private fun setZoom(ratio: Float) {
        val range = features?.zoomRange ?: return
        zoomRatio = ratio.coerceIn(range)
        camera.setZoom(zoomRatio)
        screen.zoomPill.showRatio(zoomRatio)
    }

    private fun dragTo(distancePx: Float) {
        val guide = screen.guide
        val next = dragFrames(
            dragStart, isHorizontalDrag, distancePx, guide.source, PixelSize(guide.width, guide.height),
            snapDistancePx = context.dp(CENTER_SNAP_DP).toFloat(),
        )
        fun draggedAxis(position: FramePosition) = if (isHorizontalDrag) position.lengthwise else position.crosswise
        if (draggedAxis(next) == 0f && draggedAxis(framePosition) != 0f) {
            guide.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        moveFrames(next)
    }

    private fun moveFrames(position: FramePosition) {
        val wasCentred = framePosition == FramePosition()
        framePosition = position
        screen.guide.framePosition = position
        onFramesMoved(position)
        if (wasCentred != (position == FramePosition())) render()
    }

    private fun tapFocus(x: Float, y: Float) {
        if (features?.canFocusOnPoint != true) return
        if (isFocusLocked) {
            // Melepasnya akan membuat Mode Kereta menyala tanpa fokus terkunci
            if (manualControls.isTrainMode && isTrainFocusByLock) return
            camera.releaseFocus()
            releaseLock()
            screen.guide.hideFocus()
            render()
        } else {
            camera.focusAt(x, y)
            screen.guide.showFocus(x, y, isHeld = false)
        }
    }

    private fun lockFocus(x: Float, y: Float) {
        val current = features ?: return
        // Tanpa AF maupun kunci pencahayaan tidak ada yang bisa dikunci
        val canLockExposure = current.canLockExposure && !manualControls.isManual
        if (!current.canFocusOnPoint || !(current.canAutoFocus || canLockExposure)) return
        camera.lockFocusAt(x, y)
        isFocusLocked = true
        screen.guide.showFocus(x, y, isHeld = true)
        screen.notices.showLocked(true)
        render()
    }

    // Kereta melintas di depan fokus; lensa tidak boleh mengejarnya
    private fun holdTrainFocus(isOn: Boolean) {
        releaseLock()
        screen.guide.hideFocus()
        val distance = camera.measuredFocusDistance.takeIf { isOn && features?.canHoldFocusDistance == true }
        camera.holdFocusDistance(distance)
        camera.releaseFocus()
        // Tanpa jarak yang bisa ditahan, dipakai kunci fokus biasa di tengah
        isTrainFocusByLock = isOn && distance == null
        if (isTrainFocusByLock) lockFocus(CENTRE, CENTRE)
    }

    private fun releaseLock() {
        isFocusLocked = false
        screen.notices.showLocked(false)
    }

    private fun render() {
        val current = features
        screen.flashButton.apply {
            // Tanpa aliran foto penuh, foto diam diambil dari frame dan flash tidak pernah menyala
            val canFlashPhoto = camera.canTakeFullPhoto && !manualControls.isManual
            visibility = visibleIf(current?.hasFlash == true && (isBusyRecording || canFlashPhoto))
            if (isBusyRecording) {
                isActive = isTorchOn
                badge = ""
                describe(if (isTorchOn) R.string.torch_on else R.string.torch_off)
            } else {
                isActive = camera.flashMode != FlashMode.OFF
                badge = if (camera.flashMode == FlashMode.AUTO) "A" else ""
                describe(
                    when (camera.flashMode) {
                        FlashMode.OFF -> R.string.flash_off
                        FlashMode.AUTO -> R.string.flash_auto
                        FlashMode.ON -> R.string.flash_on
                    }
                )
            }
        }
        screen.timerButton.apply {
            visibility = visibleIf(!isBusyRecording)
            val seconds = settings.timer.seconds
            isActive = settings.timer != TimerChoice.OFF
            badge = if (isActive) seconds.toString() else ""
            contentDescription = if (isActive) {
                context.getString(R.string.timer_seconds, seconds)
            } else {
                context.getString(R.string.timer_off)
            }
        }
        screen.showShutters(settings.shootMode, isBusyRecording)
        screen.guide.isGridOn = settings.isGridOn
        // Label berbagi tempat dengan keterangan "Terkunci"
        screen.guide.areLabelsShown = !isBusyRecording && !isFocusLocked

        val hasAdjustments = manualControls.render()
        val isOffCentre = framePosition != FramePosition()
        panel.showCanCenter(isOffCentre)
        val frameRates = current?.frameRates.orEmpty().map(::FpsChoice)
        settingsPanel.fps.show(settings.fps, listOf(FpsChoice.AUTO) + frameRates)
        settingsPanel.quality.show(settings.isEconomyOn)
        settingsPanel.showWatermark(settings.watermarkText)
        renderSheet(hasPanel = hasAdjustments || isOffCentre)
    }

    private fun renderSheet(hasPanel: Boolean) {
        if (openSheet == SheetPage.ADJUST && !hasPanel) openSheet = null
        screen.sheet.show(openSheet)
        screen.sheetScrim.visibility = if (openSheet == null) View.GONE else View.VISIBLE
        screen.adjustButton.apply {
            visibility = visibleIf(hasPanel)
            // Mode Kereta harus kelihatan walau lembarnya tertutup
            isActive = openSheet == SheetPage.ADJUST || manualControls.isTrainMode
            describe(
                when {
                    openSheet == SheetPage.ADJUST -> R.string.adjust_open
                    manualControls.isTrainMode -> R.string.adjust_closed_train
                    else -> R.string.adjust_closed
                }
            )
        }
        screen.settingsButton.apply {
            visibility = visibleIf(!isBusyRecording)
            isActive = openSheet == SheetPage.SETTINGS
            describe(if (isActive) R.string.settings_open else R.string.settings_closed)
        }
        screen.zoomPill.visibility = visibleIf(screen.zoomPill.hasChoices && openSheet == null)
        onSheetChanged(openSheet != null)
    }

    // INVISIBLE, bukan GONE: tombol lain tidak boleh bergeser
    private fun visibleIf(isShown: Boolean) = if (isShown) View.VISIBLE else View.INVISIBLE

    private fun View.describe(textRes: Int) {
        contentDescription = context.getString(textRes)
    }
}
