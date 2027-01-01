package com.fariq.dualcam.ui

import android.view.HapticFeedbackConstants
import android.view.View
import com.fariq.dualcam.Config
import com.fariq.dualcam.FramePosition
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.R
import com.fariq.dualcam.camera.CameraController
import com.fariq.dualcam.camera.CameraFeatures
import com.fariq.dualcam.camera.FlashMode
import com.fariq.dualcam.camera.FpsChoice
import com.fariq.dualcam.dragFrames
import com.fariq.dualcam.settings.CameraSettings
import com.fariq.dualcam.settings.TimerChoice

// Peringatan cukup sekali per aplikasi dibuka, bukan per activity
private var isFlashWarningShown = false
private const val CENTER_SNAP_DP = 8
private const val CENTRE = 0.5f

/** Menyambungkan tombol flash, timer, grid, Atur, zoom, fokus, dan geser area. */
class CameraControls(
    private val screen: CameraScreen,
    private val camera: CameraController,
    private val settings: CameraSettings,
    private val showMessage: (String) -> Unit,
    private val onStandbyTargetChanged: () -> Unit,
    private val onTimestampToggled: (isOn: Boolean) -> Unit,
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
    private var isPanelOpen = false
    private var dragStart = FramePosition()
    private var isHorizontalDrag = false
    private val manualControls = ManualControls(
        screen.exposurePanel, camera, showMessage, onTrainModeChanged = ::holdTrainFocus, onFpsPicked = ::applyFps,
        onChanged = { render() },
    )

    /** Bertahan selama activity hidup; kembali ke tengah saat aplikasi dibuka ulang. */
    var framePosition = FramePosition()
        private set

    val timer: TimerChoice get() = settings.timer
    val isPreRollOn: Boolean get() = settings.isPreRollOn
    val isTimestampOn: Boolean get() = settings.isTimestampOn
    val fps: Int get() = settings.fps.encoderFps

    init {
        camera.setFps(settings.fps)
        camera.setEconomy(settings.isEconomyOn)
        screen.flashButton.setOnClickListener { toggleFlash() }
        screen.timerButton.setOnClickListener {
            settings.timer = TimerChoice.entries[(settings.timer.ordinal + 1) % TimerChoice.entries.size]
            render()
        }
        screen.gridButton.setOnClickListener {
            settings.isGridOn = !settings.isGridOn
            render()
        }
        screen.exposurePanel.preRollButton.setOnClickListener {
            settings.isPreRollOn = !settings.isPreRollOn
            render()
            onStandbyTargetChanged()
        }
        screen.exposurePanel.timestampButton.setOnClickListener {
            settings.isTimestampOn = !settings.isTimestampOn
            render()
            onTimestampToggled(settings.isTimestampOn)
            onStandbyTargetChanged()
        }
        screen.exposurePanel.economyButton.setOnClickListener {
            settings.isEconomyOn = !settings.isEconomyOn
            camera.setEconomy(settings.isEconomyOn)
            render()
        }
        screen.adjustButton.setOnClickListener {
            isPanelOpen = !isPanelOpen
            render()
        }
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
        screen.exposurePanel.centerButton.setOnClickListener { moveFrames(FramePosition()) }
        screen.guide.onCenterRequested = { moveFrames(FramePosition()) }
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
        screen.gridButton.apply {
            visibility = visibleIf(!isBusyRecording)
            isActive = settings.isGridOn
            describe(if (isActive) R.string.grid_on else R.string.grid_off)
        }
        screen.guide.isGridOn = settings.isGridOn
        // Label berbagi tempat dengan keterangan "Terkunci"
        screen.guide.areLabelsShown = !isBusyRecording && !isFocusLocked

        val hasAdjustments = manualControls.render(isBusyRecording)
        val isOffCentre = framePosition != FramePosition()
        // Saat merekam tanpa pengaturan dan semua area di tengah, panelnya kosong
        val hasPanel = !isBusyRecording || hasAdjustments || isOffCentre
        val isPanelShown = isPanelOpen && hasPanel
        screen.adjustButton.apply {
            visibility = visibleIf(hasPanel)
            // Mode Kereta harus kelihatan walau panelnya tertutup
            isActive = isPanelShown || manualControls.isTrainMode
            describe(
                when {
                    isPanelShown -> R.string.adjust_open
                    manualControls.isTrainMode -> R.string.adjust_closed_train
                    else -> R.string.adjust_closed
                }
            )
        }
        screen.exposurePanel.apply {
            visibility = if (isPanelShown) View.VISIBLE else View.GONE
            showCanCenter(isOffCentre)
            (reportButton.parent as View).visibility = visibleIf(!isBusyRecording)
            (preRollButton.parent as View).visibility = visibleIf(!isBusyRecording)
            showPreRoll(settings.isPreRollOn)
            showToggles(!isBusyRecording)
            showTimestamp(settings.isTimestampOn)
            showEconomy(settings.isEconomyOn)
        }
        screen.zoomPill.visibility = visibleIf(screen.zoomPill.hasChoices && !isPanelShown)
    }

    // INVISIBLE, bukan GONE: tombol lain tidak boleh bergeser
    private fun visibleIf(isShown: Boolean) = if (isShown) View.VISIBLE else View.INVISIBLE

    private fun View.describe(textRes: Int) {
        contentDescription = context.getString(textRes)
    }
}
