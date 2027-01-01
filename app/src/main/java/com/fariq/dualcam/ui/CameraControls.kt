package com.fariq.dualcam.ui

import android.view.HapticFeedbackConstants
import android.view.View
import com.fariq.dualcam.FramePosition
import com.fariq.dualcam.PixelSize
import com.fariq.dualcam.R
import com.fariq.dualcam.camera.CameraController
import com.fariq.dualcam.camera.CameraFeatures
import com.fariq.dualcam.camera.FlashMode
import com.fariq.dualcam.dragFrames
import com.fariq.dualcam.settings.CameraSettings
import com.fariq.dualcam.settings.TimerChoice

// Peringatan cukup sekali per aplikasi dibuka, bukan per activity
private var isFlashWarningShown = false
private const val CENTER_SNAP_DP = 8

/** Menyambungkan tombol flash, timer, grid, Atur, zoom, EV, fokus, dan geser area. */
class CameraControls(
    private val screen: CameraScreen,
    private val camera: CameraController,
    private val settings: CameraSettings,
    private val showMessage: (String) -> Unit,
    private val onPreRollChanged: () -> Unit,
    private val onFramesMoved: (FramePosition) -> Unit,
) {
    private val context = screen.context
    private var features: CameraFeatures? = null
    private var isBusyRecording = false
    private var isTorchOn = false
    private var zoomRatio = 1f
    private var isFocusLocked = false
    private var isPanelOpen = false
    private var dragStart = FramePosition()
    private var isHorizontalDrag = false

    /** Bertahan selama activity hidup; kembali ke tengah saat aplikasi dibuka ulang. */
    var framePosition = FramePosition()
        private set

    val timer: TimerChoice get() = settings.timer
    val isPreRollOn: Boolean get() = settings.isPreRollOn

    init {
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
            onPreRollChanged()
        }
        screen.adjustButton.setOnClickListener {
            isPanelOpen = !isPanelOpen
            render()
        }
        screen.zoomPill.onZoomPicked = ::setZoom
        screen.exposurePanel.ruler.onStepChanged = {
            camera.setExposureStep(it)
            screen.exposurePanel.showExposureStep()
        }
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
        screen.exposurePanel.ruler.apply {
            stepEv = newFeatures.exposureStepEv
            steps = newFeatures.exposureSteps
        }
        screen.exposurePanel.showExposureStep()
        render()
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
        if (!current.canFocusOnPoint || !(current.canAutoFocus || current.canLockExposure)) return
        camera.lockFocusAt(x, y)
        isFocusLocked = true
        screen.guide.showFocus(x, y, isHeld = true)
        screen.notices.showLocked(true)
        render()
    }

    private fun releaseLock() {
        isFocusLocked = false
        screen.notices.showLocked(false)
    }

    private fun render() {
        val current = features
        screen.flashButton.apply {
            // Tanpa aliran foto penuh, foto diam diambil dari frame dan flash tidak pernah menyala
            visibility = visibleIf(current?.hasFlash == true && (isBusyRecording || camera.canTakeFullPhoto))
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

        val hasExposure = current != null && current.exposureSteps.first < current.exposureSteps.last
        val isOffCentre = framePosition != FramePosition()
        // Saat merekam tanpa EV dan semua area di tengah, panelnya kosong
        val hasPanel = !isBusyRecording || hasExposure || isOffCentre
        val isPanelShown = isPanelOpen && hasPanel
        screen.adjustButton.apply {
            visibility = visibleIf(hasPanel)
            isActive = isPanelShown
            describe(if (isPanelShown) R.string.adjust_open else R.string.adjust_closed)
        }
        screen.exposurePanel.apply {
            visibility = if (isPanelShown) View.VISIBLE else View.GONE
            showHasExposure(hasExposure)
            showCanCenter(isOffCentre)
            (reportButton.parent as View).visibility = visibleIf(!isBusyRecording)
            (preRollButton.parent as View).visibility = visibleIf(!isBusyRecording)
            showPreRoll(settings.isPreRollOn)
        }
        screen.zoomPill.visibility = visibleIf(screen.zoomPill.hasChoices && !isPanelShown)
    }

    // INVISIBLE, bukan GONE: tombol lain tidak boleh bergeser
    private fun visibleIf(isShown: Boolean) = if (isShown) View.VISIBLE else View.INVISIBLE

    private fun View.describe(textRes: Int) {
        contentDescription = context.getString(textRes)
    }
}
