package com.fariq.dualcam.camera

import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.MeteringRectangle
import android.os.Build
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
)

/** Pilihan pengguna yang bertahan melewati tutup buka kamera (lampu tidak). */
internal data class ShotSettings(
    val zoomRatio: Float = 1f,
    val exposureStep: Int = 0,
    val isTorchOn: Boolean = false,
    val flashMode: FlashMode = FlashMode.OFF,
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

        val afMode = when {
            focusPoint != null && canAutoFocus -> CaptureRequest.CONTROL_AF_MODE_AUTO
            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO in afModes ->
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            else -> null
        }
        afMode?.let { request.set(CaptureRequest.CONTROL_AF_MODE, it) }
        if (focusPoint != null && region != null) {
            val rect = meteringRect(focusPoint.x, focusPoint.y, sensorOrientation, stream, region)
            val regions = arrayOf(
                MeteringRectangle(rect.left, rect.top, rect.width, rect.height, MeteringRectangle.METERING_WEIGHT_MAX),
            )
            if (hasAfRegions) request.set(CaptureRequest.CONTROL_AF_REGIONS, regions)
            if (hasAeRegions) request.set(CaptureRequest.CONTROL_AE_REGIONS, regions)
        }
        if (features.canLockExposure) request.set(CaptureRequest.CONTROL_AE_LOCK, isExposureLocked)

        if (!features.hasFlash) return
        val isFlashing = !settings.isTorchOn && flash != FlashMode.OFF
        request.set(
            CaptureRequest.CONTROL_AE_MODE,
            when {
                !isFlashing -> CaptureRequest.CONTROL_AE_MODE_ON
                flash == FlashMode.AUTO -> CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH
                else -> CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH
            },
        )
        request.set(
            CaptureRequest.FLASH_MODE,
            if (settings.isTorchOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF,
        )
    }
}
