package com.fariq.dualcam.camera

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.util.Size
import com.fariq.dualcam.Config
import java.util.Locale
import kotlin.math.roundToInt

private const val NANOS_PER_SECOND = 1_000_000_000.0
private const val PIXELS_PER_MEGAPIXEL = 1_000_000.0

/** minFrameDurationNs bernilai 0 berarti kamera tidak memberi tahu. */
data class SizeCapability(val width: Int, val height: Int, val minFrameDurationNs: Long)

data class CameraCapability(
    val id: String,
    val hardwareLevel: String,
    val previewSizes: List<SizeCapability>,
    val jpegSizes: List<SizeCapability>,
    val highResolutionJpegSizes: List<SizeCapability>,
    val maximumResolutionJpegSizes: List<SizeCapability>,
    val supportsPixelMode: Boolean,
)

fun readBackCameras(context: Context): List<CameraCapability> =
    readEachBackCamera(context).mapNotNull { (_, camera) -> camera.getOrNull() }

fun formatSize(size: SizeCapability): String {
    val megapixels = size.width.toLong() * size.height / PIXELS_PER_MEGAPIXEL
    val frameRate = if (size.minFrameDurationNs > 0) {
        "${(NANOS_PER_SECOND / size.minFrameDurationNs).roundToInt()} fps"
    } else {
        "fps ?"
    }
    return String.format(Locale.US, "%dx%d (%.1f MP, %s)", size.width, size.height, megapixels, frameRate)
}

/** Teks diagnosis untuk dibagikan; sengaja tanpa nomor seri, akun, atau lokasi. */
fun buildDeviceReport(context: Context): String = buildString {
    appendLine("${Build.MANUFACTURER} ${Build.MODEL}")
    appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    appendCameras(context)
    appendEncoders()
}

// Satu kamera yang rusak tidak boleh menggagalkan laporan kamera lain
private fun readEachBackCamera(context: Context): List<Pair<String, Result<CameraCapability>>> {
    val manager = context.getSystemService(CameraManager::class.java)
    return manager.cameraIdList.mapNotNull { id ->
        val camera = runCatching {
            val characteristics = manager.getCameraCharacteristics(id)
            val facing = characteristics.get(CameraCharacteristics.LENS_FACING)
            if (facing != CameraCharacteristics.LENS_FACING_BACK) return@mapNotNull null
            readCamera(id, characteristics)
        }
        id to camera
    }
}

private fun readCamera(id: String, characteristics: CameraCharacteristics): CameraCapability {
    val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
    val maximumMap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION)
    } else {
        null
    }
    return CameraCapability(
        id = id,
        hardwareLevel = nameHardwareLevel(
            characteristics.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL),
        ),
        previewSizes = map?.let {
            measureSizes(it.getOutputSizes(SurfaceTexture::class.java)) { size ->
                it.getOutputMinFrameDuration(SurfaceTexture::class.java, size)
            }
        }.orEmpty(),
        jpegSizes = measureJpegSizes(map, map?.getOutputSizes(ImageFormat.JPEG)),
        highResolutionJpegSizes = measureJpegSizes(map, map?.getHighResolutionOutputSizes(ImageFormat.JPEG)),
        maximumResolutionJpegSizes = measureJpegSizes(
            maximumMap,
            listOfNotNull(
                maximumMap?.getOutputSizes(ImageFormat.JPEG),
                maximumMap?.getHighResolutionOutputSizes(ImageFormat.JPEG),
            ).flatMap { it.asList() }.toTypedArray(),
        ),
        supportsPixelMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            CaptureRequest.SENSOR_PIXEL_MODE in characteristics.availableCaptureRequestKeys,
    )
}

// Durasi harus dibaca dari peta yang sama dengan asal ukurannya
private fun measureJpegSizes(map: StreamConfigurationMap?, sizes: Array<Size>?): List<SizeCapability> =
    map?.let { measureSizes(sizes) { size -> it.getOutputMinFrameDuration(ImageFormat.JPEG, size) } }.orEmpty()

private fun measureSizes(sizes: Array<Size>?, readMinFrameDurationNs: (Size) -> Long): List<SizeCapability> =
    sizes.orEmpty()
        .sortedByDescending { it.width.toLong() * it.height }
        .map { SizeCapability(it.width, it.height, readMinFrameDurationNs(it)) }

private fun nameHardwareLevel(level: Int?): String = when (level) {
    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
    null -> "tidak ada"
    else -> "tidak dikenal ($level)"
}

private fun StringBuilder.appendCameras(context: Context) {
    val cameras = try {
        readEachBackCamera(context)
    } catch (e: Exception) {
        appendLine("\nGagal membaca daftar kamera: ${e.message}")
        return
    }
    if (cameras.isEmpty()) appendLine("\nKamera belakang: tidak ada")
    for ((id, read) in cameras) {
        read.fold(
            onSuccess = { appendCamera(it) },
            onFailure = { appendLine("\nKamera $id gagal dibaca: ${it.message}") },
        )
    }
}

private fun StringBuilder.appendCamera(camera: CameraCapability) {
    appendLine("\nKamera belakang ${camera.id}")
    appendLine("Level perangkat keras: ${camera.hardwareLevel}")
    appendSizes("Ukuran SurfaceTexture", camera.previewSizes)
    appendSizes("Ukuran JPEG", camera.jpegSizes)
    appendSizes("JPEG resolusi tinggi", camera.highResolutionJpegSizes)
    appendSizes("JPEG mode resolusi maksimum", camera.maximumResolutionJpegSizes)
    appendLine("SENSOR_PIXEL_MODE: ${describeSupport(camera.supportsPixelMode)}")
}

private fun StringBuilder.appendSizes(title: String, sizes: List<SizeCapability>) {
    if (sizes.isEmpty()) {
        appendLine("$title: tidak ada")
        return
    }
    appendLine("$title:")
    sizes.forEach { appendLine("  ${formatSize(it)}") }
}

private fun StringBuilder.appendEncoders() {
    appendLine("\nEncoder H.264")
    try {
        val encoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { codec ->
            codec.isEncoder && codec.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) }
        }
        if (encoders.isEmpty()) appendLine("tidak ada")
        encoders.forEach { appendEncoder(it) }
    } catch (e: Exception) {
        appendLine("Gagal membaca encoder: ${e.message}")
    }
}

private fun StringBuilder.appendEncoder(codec: MediaCodecInfo) {
    appendLine(codec.name)
    val capabilities = codec.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
    val video = capabilities.videoCapabilities
    if (video == null) {
        appendLine("  kemampuan video: tidak ada")
        return
    }
    appendLine("  Lebar maks ${video.supportedWidths.upper}, tinggi maks ${video.supportedHeights.upper}")
    val landscape = Config.LANDSCAPE_WIDTH to Config.LANDSCAPE_HEIGHT
    val portrait = Config.LANDSCAPE_HEIGHT to Config.LANDSCAPE_WIDTH
    for ((width, height) in listOf(landscape, portrait)) {
        val isSupported = video.areSizeAndRateSupported(width, height, Config.FPS.toDouble())
        appendLine("  ${width}x$height ${Config.FPS} fps: ${describeSupport(isSupported)}")
    }
    appendLine("  maxSupportedInstances: ${capabilities.maxSupportedInstances}")
}

private fun describeSupport(isSupported: Boolean) = if (isSupported) "didukung" else "tidak didukung"
