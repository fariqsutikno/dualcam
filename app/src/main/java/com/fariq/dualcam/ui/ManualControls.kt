package com.fariq.dualcam.ui

import com.fariq.dualcam.R
import com.fariq.dualcam.camera.CameraController
import com.fariq.dualcam.camera.CameraFeatures
import com.fariq.dualcam.camera.ManualRanges
import com.fariq.dualcam.camera.WhiteBalance
import com.fariq.dualcam.camera.isTrainShutter
import com.fariq.dualcam.camera.isoSteps
import com.fariq.dualcam.camera.limitShutter
import com.fariq.dualcam.camera.longestShutterNs
import com.fariq.dualcam.camera.nearestStepIndex
import com.fariq.dualcam.camera.shutterSteps
import com.fariq.dualcam.camera.startingExposure
import com.fariq.dualcam.camera.trainExposure

/** EV, ISO, shutter, white balance, dan Mode Kereta di lembar Atur. */
class ManualControls(
    private val panel: ExposurePanel,
    private val camera: CameraController,
    private val showMessage: (String) -> Unit,
    private val onTrainModeChanged: (isOn: Boolean) -> Unit,
    private val onChanged: () -> Unit,
) {
    private val context = panel.context
    private var features: CameraFeatures? = null
    private var preferred = Adjustment.EV
    // Yang benar-benar tampil; EV misalnya hilang selama manual
    private var shown: Adjustment? = null
    private var exposureStep = 0

    var isTrainMode = false
        private set
    val isManual get() = camera.manualExposure != null

    init {
        panel.adjustments.onPicked = {
            preferred = it
            onChanged()
        }
        panel.whiteBalances.onPicked = {
            camera.setWhiteBalance(it)
            onChanged()
        }
        panel.ruler.onStepChanged = ::pickStep
        panel.autoButton.setOnClickListener { resetToAuto() }
        // Juga terpanggil saat render menyamakan sakelarnya
        panel.trainSwitch.setOnCheckedChangeListener { _, isOn -> if (isOn != isTrainMode) toggleTrainMode() }
    }

    fun showFeatures(newFeatures: CameraFeatures) {
        features = newFeatures
        exposureStep = exposureStep.coerceIn(newFeatures.exposureSteps.first, newFeatures.exposureSteps.last)
    }

    /** Setelah fps naik, shutter manual bisa lebih lama dari satu frame. */
    fun limitShutterToFrame() {
        val manual = camera.manualExposure ?: return
        val ranges = features?.manual ?: return
        camera.setManualExposure(limitShutter(manual, ranges, longestShutterNs(camera.fps.encoderFps)).exposure)
    }

    /** @return false kalau HP tidak menawarkan satu pengaturan pun. */
    fun render(): Boolean {
        val current = features
        val offered = current?.let(::offeredAdjustments).orEmpty()
        shown = preferred.takeIf { it in offered } ?: offered.firstOrNull()
        panel.showAdjustments(offered, shown)
        panel.showTrainMode(current?.manual?.let { isTrainMode })
        panel.showWhiteBalances(
            current?.whiteBalances.orEmpty(),
            camera.whiteBalance.takeIf { shown == Adjustment.WHITE_BALANCE },
        )
        when (shown) {
            Adjustment.EV -> showExposureRuler(checkNotNull(current))
            Adjustment.ISO -> showIsoRuler(checkNotNull(current?.manual))
            Adjustment.SHUTTER -> showShutterRuler(checkNotNull(current?.manual))
            Adjustment.WHITE_BALANCE -> showWhiteBalanceValue()
            null -> Unit
        }
        return offered.isNotEmpty() || current?.manual != null
    }

    private fun offeredAdjustments(current: CameraFeatures) = listOfNotNull(
        Adjustment.EV.takeIf { !isManual && current.exposureSteps.first < current.exposureSteps.last },
        Adjustment.ISO.takeIf { current.manual != null },
        Adjustment.SHUTTER.takeIf { current.manual != null },
        Adjustment.WHITE_BALANCE.takeIf { current.whiteBalances.any { it != WhiteBalance.AUTO } },
    )

    private fun showExposureRuler(current: CameraFeatures) {
        val first = current.exposureSteps.first
        fun describe(index: Int) =
            context.getString(R.string.exposure_value, formatExposure(first + index, current.exposureStepEv))
        val index = exposureStep - first
        panel.showValue(describe(index), hasRuler = true)
        panel.ruler.show(current.exposureSteps.count(), index, defaultIndex = -first, ::describe)
    }

    // Langkah 0 selalu Auto
    private fun showIsoRuler(ranges: ManualRanges) {
        val steps = isoSteps(ranges.iso)
        val iso = camera.manualExposure?.iso
        val index = iso?.let { 1 + nearestStepIndex(steps.map(Int::toLong), it.toLong()) } ?: 0
        fun describe(step: Int) =
            if (step == 0) context.getString(R.string.iso_auto) else formatIso(steps[step - 1])
        panel.showValue(iso?.let(::formatIso) ?: describe(0), hasRuler = true)
        panel.ruler.show(steps.size + 1, index, defaultIndex = 0, ::describe)
    }

    private fun showShutterRuler(ranges: ManualRanges) {
        val steps = shutterSteps(ranges.shutterNs, camera.fps.encoderFps)
        val shutterNs = camera.manualExposure?.shutterNs
        val index = shutterNs?.let { 1 + nearestStepIndex(steps, it) } ?: 0
        fun describeShutter(ns: Long) = context.getString(R.string.shutter_value, formatShutter(ns))
        fun describe(step: Int) =
            if (step == 0) context.getString(R.string.shutter_auto) else describeShutter(steps[step - 1])
        panel.showValue(shutterNs?.let(::describeShutter) ?: describe(0), hasRuler = true)
        panel.ruler.show(steps.size + 1, index, defaultIndex = 0, ::describe)
    }

    private fun showWhiteBalanceValue() {
        val name = context.getString(WHITE_BALANCE_LABELS.getValue(camera.whiteBalance)).replace('\n', ' ')
        panel.showValue(context.getString(R.string.white_balance_value, name), hasRuler = false)
    }

    private fun resetToAuto() {
        val current = features ?: return
        when (shown) {
            Adjustment.EV -> {
                exposureStep = 0.coerceIn(current.exposureSteps.first, current.exposureSteps.last)
                camera.setExposureStep(exposureStep)
            }
            Adjustment.ISO, Adjustment.SHUTTER -> returnToAuto()
            Adjustment.WHITE_BALANCE -> camera.setWhiteBalance(WhiteBalance.AUTO)
            null -> return
        }
        onChanged()
    }

    private fun pickStep(index: Int) {
        val current = features ?: return
        when (shown) {
            Adjustment.EV -> {
                exposureStep = current.exposureSteps.first + index
                camera.setExposureStep(exposureStep)
            }
            Adjustment.ISO, Adjustment.SHUTTER -> pickManualStep(current.manual ?: return, index)
            Adjustment.WHITE_BALANCE, null -> return
        }
        onChanged()
    }

    // Kamera tidak bisa mengotomatiskan salah satu saja: yang tidak dipilih memakai nilai terukur
    private fun pickManualStep(ranges: ManualRanges, index: Int) {
        if (index == 0) return returnToAuto()
        val base = camera.manualExposure ?: startingExposure(camera.measuredExposure, ranges, camera.fps.encoderFps)
        val picked = if (shown == Adjustment.ISO) {
            base.copy(iso = isoSteps(ranges.iso)[index - 1])
        } else {
            base.copy(shutterNs = shutterSteps(ranges.shutterNs, camera.fps.encoderFps)[index - 1])
        }
        camera.setManualExposure(picked)
        // Pilihan pengguna tetap dipakai, hanya modenya yang ditinggalkan
        if (!isTrainShutter(picked)) leaveTrainMode()
    }

    private fun returnToAuto() {
        camera.setManualExposure(null)
        leaveTrainMode()
    }

    private fun leaveTrainMode() {
        if (!isTrainMode) return
        isTrainMode = false
        onTrainModeChanged(false)
    }

    private fun toggleTrainMode() {
        val ranges = features?.manual ?: return
        val measured = camera.measuredExposure
        when {
            isTrainMode -> returnToAuto()
            measured == null -> showMessage(context.getString(R.string.train_mode_unavailable))
            else -> {
                val train = trainExposure(measured, ranges)
                camera.setManualExposure(train.exposure)
                isTrainMode = true
                onTrainModeChanged(true)
                if (train.isTooDark) showMessage(context.getString(R.string.train_mode_too_dark))
            }
        }
        // Juga saat ditolak, supaya sakelarnya kembali mati
        onChanged()
    }
}
