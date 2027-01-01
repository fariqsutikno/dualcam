package com.fariq.dualcam.camera

import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.MeteringRectangle
import android.os.Build
import android.util.Range
import com.fariq.dualcam.Config
import com.fariq.dualcam.PixelSize

enum class FlashMode { OFF, AUTO, ON }

/** Kontrol yang ditawarkan HP ini; yang tidak dilaporkan disembunyikan. */
data class CameraFeatures(
    val zoomRange: ClosedFloatingPointRange<Float>,
    /** 0..0 berarti HP tidak menawarkan EV. */
    val exposureSteps: IntRange,
    val exposureStepEv: Float,
    val hasFlash: Boolean,
    val canFocusOnPoint: Boolean,
    val canAutoFocus: Boolean,
    val canLockExposure: Boolean,
    /** null berarti ISO, shutter, dan Mode Kereta tidak ditawarkan. */
    val manual: ManualRanges?,
    val canHoldFocusDistance: Boolean,
    val whiteBalances: List<WhiteBalance>,
    /** Baru diketahui setelah ukuran sumber dipilih. */
    val frameRates: List<Int> = listOf(Config.DEFAULT_FPS),
)

/** Pilihan pengguna yang bertahan melewati tutup buka kamera (lampu tidak). */
internal data class ShotSettings(
    val zoomRatio: Float = 1f,
    val exposureStep: Int = 0,
    val isTorchOn: Boolean = false,
    val flashMode: FlashMode = FlashMode.OFF,
    /** null berarti pencahayaan otomatis. */
    val manualExposure: ManualExposure? = null,
    val whiteBalance: WhiteBalance = WhiteBalance.AUTO,
    /** Dioptri; null berarti fokus tidak ditahan di jarak tertentu. */
    val heldFocusDistance: Float? = null,
    val fps: FpsChoice = FpsChoice.AUTO,
)

private val AWB_MODES = mapOf(
    WhiteBalance.AUTO to CaptureRequest.CONTROL_AWB_MODE_AUTO,
    WhiteBalance.SUNNY to CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT,
    WhiteBalance.CLOUDY to CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT,
    WhiteBalance.SHADE to CaptureRequest.CONTROL_AWB_MODE_SHADE,
    WhiteBalance.INCANDESCENT to CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT,
    WhiteBalance.FLUORESCENT to CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT,
)

/** Titik ketukan di preview, 0..1. */
internal data class ViewPoint(val x: Float, val y: Float)

/** Kemampuan satu kamera, dan satu-satunya tempat pilihan pengguna diubah menjadi isi request. */
internal class CameraLimits(characteristics: CameraCharacteristics) {
    val sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
    private val array = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
        ?.let { PixelSize(it.width(), it.height()) }
    private val zoomRatioRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
    } else {
        null
    }
    private val afModes = characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: intArrayOf()
    val canAutoFocus = CaptureRequest.CONTROL_AF_MODE_AUTO in afModes
    private val hasAfRegions =
        (characteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0) > 0 && canAutoFocus
    private val hasAeRegions = (characteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0) > 0

    private val noiseReductionModes =
        characteristics.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES) ?: intArrayOf()
    private val edgeModes = characteristics.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES) ?: intArrayOf()

    private val hasManualSensor = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in
        (characteristics.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf())
    private val manualRanges = run {
        val iso = characteristics.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val shutterNs = characteristics.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        if (hasManualSensor && iso != null && shutterNs != null) {
            ManualRanges(iso.lower..iso.upper, shutterNs.lower..shutterNs.upper)
        } else {
            null
        }
    }
    private val aeFpsRanges = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        .orEmpty().map { it.lower..it.upper }
    val fixedFrameRates = aeFpsRanges.filter { it.first == it.last }.map { it.last }
    private val awbModes = characteristics.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES) ?: intArrayOf()

    val features = run {
        val maxDigitalZoom = characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f
        val stepEv = characteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0f
        val steps = characteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            ?.takeIf { stepEv > 0f }
        CameraFeatures(
            zoomRange = zoomRatioRange?.let { it.lower..it.upper }
                ?: 1f..(if (array == null) 1f else maxDigitalZoom.coerceAtLeast(1f)),
            exposureSteps = steps?.let { it.lower..it.upper } ?: 0..0,
            exposureStepEv = stepEv,
            hasFlash = characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true,
            canFocusOnPoint = array != null && (hasAfRegions || hasAeRegions),
            canAutoFocus = canAutoFocus,
            canLockExposure = characteristics.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE) == true,
            manual = manualRanges,
            // 0 berarti lensanya tidak bisa digerakkan
            canHoldFocusDistance = hasManualSensor &&
                (characteristics.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f) > 0f,
            whiteBalances = WhiteBalance.entries.filter { AWB_MODES.getValue(it) in awbModes },
        )
    }

    /** Untuk aliran video saja: pengolahan mutu tinggi di HP murah membuat frame terlewat. */
    fun favorFrameRate(request: CaptureRequest.Builder) {
        if (CaptureRequest.NOISE_REDUCTION_MODE_FAST in noiseReductionModes) {
            request.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_FAST)
        }
        if (CaptureRequest.EDGE_MODE_FAST in edgeModes) {
            request.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_FAST)
        }
    }

    /** [flash] selain OFF hanya untuk foto; lampu yang menyala mengalahkannya. */
    fun applyTo(
        request: CaptureRequest.Builder,
        settings: ShotSettings,
        stream: PixelSize,
        focusPoint: ViewPoint?,
        isExposureLocked: Boolean,
        flash: FlashMode,
    ) {
        val zoomRatio = settings.zoomRatio.coerceIn(features.zoomRange)
        // Kalau tidak dilaporkan, laju frame dibiarkan diatur kamera
        chooseAeFpsRange(settings.fps, aeFpsRanges)?.let {
            request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(it.first, it.last))
        }
        var region = array?.let { ArrayRect(0, 0, it.width, it.height) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && zoomRatioRange != null) {
            request.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoomRatio)
        } else if (array != null) {
            val crop = cropRegion(array, zoomRatio)
            request.set(
                CaptureRequest.SCALER_CROP_REGION,
                Rect(crop.left, crop.top, crop.left + crop.width, crop.top + crop.height),
            )
            region = crop
        }
        request.set(
            CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
            settings.exposureStep.coerceIn(features.exposureSteps.first, features.exposureSteps.last),
        )

        if (settings.whiteBalance in features.whiteBalances) {
            request.set(CaptureRequest.CONTROL_AWB_MODE, AWB_MODES.getValue(settings.whiteBalance))
        }

        // Ketukan fokus mengalahkan jarak yang ditahan
        val heldDistance = settings.heldFocusDistance.takeIf { focusPoint == null && features.canHoldFocusDistance }
        val afMode = when {
            heldDistance != null -> CaptureRequest.CONTROL_AF_MODE_OFF
            focusPoint != null && canAutoFocus -> CaptureRequest.CONTROL_AF_MODE_AUTO
            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO in afModes ->
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            else -> null
        }
        afMode?.let { request.set(CaptureRequest.CONTROL_AF_MODE, it) }
        heldDistance?.let { request.set(CaptureRequest.LENS_FOCUS_DISTANCE, it) }
        if (focusPoint != null && region != null) {
            val rect = meteringRect(focusPoint.x, focusPoint.y, sensorOrientation, stream, region)
            val regions = arrayOf(
                MeteringRectangle(rect.left, rect.top, rect.width, rect.height, MeteringRectangle.METERING_WEIGHT_MAX),
            )
            if (hasAfRegions) request.set(CaptureRequest.CONTROL_AF_REGIONS, regions)
            if (hasAeRegions) request.set(CaptureRequest.CONTROL_AE_REGIONS, regions)
        }
        if (features.canLockExposure) request.set(CaptureRequest.CONTROL_AE_LOCK, isExposureLocked)

        val manual = settings.manualExposure
        val ranges = features.manual
        if (manual != null && ranges != null) {
            request.set(CaptureRequest.SENSOR_SENSITIVITY, manual.iso.coerceIn(ranges.iso))
            request.set(
                CaptureRequest.SENSOR_EXPOSURE_TIME,
                manual.shutterNs.coerceAtMost(longestShutterNs(settings.fps.encoderFps)).coerceIn(ranges.shutterNs),
            )
            request.set(CaptureRequest.SENSOR_FRAME_DURATION, longestShutterNs(settings.fps.encoderFps))
        }

        val isFlashing = !settings.isTorchOn && flash != FlashMode.OFF
        request.set(
            CaptureRequest.CONTROL_AE_MODE,
            when {
                manual != null && ranges != null -> CaptureRequest.CONTROL_AE_MODE_OFF
                !isFlashing || !features.hasFlash -> CaptureRequest.CONTROL_AE_MODE_ON
                flash == FlashMode.AUTO -> CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH
                else -> CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH
            },
        )
        if (!features.hasFlash) return
        request.set(
            CaptureRequest.FLASH_MODE,
            if (settings.isTorchOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF,
        )
    }
}
