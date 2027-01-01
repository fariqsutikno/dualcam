package com.fariq.dualcam.camera

import android.util.Range
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.fariq.dualcam.Config
import com.fariq.dualcam.R
import com.fariq.dualcam.gl.RenderPipeline

/** Mengikat kamera belakang ke siklus hidup activity dan mengalirkan gambarnya ke pipeline. */
class CameraController(
    private val activity: ComponentActivity,
    private val onError: (String) -> Unit,
    private val onReadyChanged: (isReady: Boolean) -> Unit,
) {
    private val providerFuture = ProcessCameraProvider.getInstance(activity)
    private var wantedPipeline: RenderPipeline? = null
    private var boundPreview: Preview? = null
    private var stopWatchingState: () -> Unit = {}

    /** Aman dipanggil berulang untuk pipeline yang sama. */
    fun start(pipeline: RenderPipeline) {
        if (wantedPipeline === pipeline) return
        stop()
        wantedPipeline = pipeline
        providerFuture.addListener({ if (wantedPipeline === pipeline) bind(pipeline) }, activity.mainExecutor)
    }

    fun stop() {
        wantedPipeline = null
        stopWatchingState()
        stopWatchingState = {}
        boundPreview?.let { providerFuture.get().unbind(it) }
        boundPreview = null
        onReadyChanged(false)
    }

    private fun bind(pipeline: RenderPipeline) {
        try {
            val provider = providerFuture.get()
            val selector = CameraSelector.DEFAULT_BACK_CAMERA
            if (!provider.hasCamera(selector)) return fail(activity.getString(R.string.no_back_camera))
            val preview = buildPreview(provider.getCameraInfo(selector).supportedFrameRateRanges)
            preview.setSurfaceProvider { request -> supplySurface(pipeline, request) }
            val camera = provider.bindToLifecycle(activity, selector, preview)
            boundPreview = preview
            watchState(camera.cameraInfo.cameraState)
        } catch (e: Exception) {
            fail(activity.getString(R.string.camera_setup_failed, e.message))
        }
    }

    // Lupakan pipeline supaya start berikutnya mencoba lagi
    private fun fail(message: String) {
        wantedPipeline = null
        onError(message)
    }

    private fun buildPreview(supportedFrameRates: Set<Range<Int>>): Preview {
        // Tanpa strategi eksplisit CameraX bebas memilih ukuran preview yang lebih kecil
        val resolution = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(Config.CAMERA_WIDTH, Config.CAMERA_HEIGHT),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                )
            )
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .build()
        val builder = Preview.Builder().setResolutionSelector(resolution)
        val frameRate = Range(Config.FPS, Config.FPS)
        if (frameRate in supportedFrameRates) builder.setTargetFrameRate(frameRate)
        return builder.build()
    }

    private fun supplySurface(pipeline: RenderPipeline, request: SurfaceRequest) {
        val size = request.resolution
        val surface = pipeline.openCameraInput(size.width, size.height)
        if (surface == null) {
            request.willNotProvideSurface()
        } else {
            request.provideSurface(surface, activity.mainExecutor) { pipeline.closeCameraInput(surface) }
        }
    }

    private fun watchState(state: LiveData<CameraState>) {
        var reportedCode: Int? = null
        val observer = Observer<CameraState> {
            onReadyChanged(it.type == CameraState.Type.OPEN)
            val code = it.error?.code
            // CameraX mencoba membuka ulang, jadi error yang sama bisa datang berkali-kali
            if (code != null && code != reportedCode) onError(describeError(code))
            if (code != null || it.type == CameraState.Type.OPEN) reportedCode = code
        }
        state.observe(activity, observer)
        stopWatchingState = { state.removeObserver(observer) }
    }

    private fun describeError(code: Int): String = when (code) {
        CameraState.ERROR_CAMERA_IN_USE, CameraState.ERROR_MAX_CAMERAS_IN_USE ->
            activity.getString(R.string.camera_in_use)
        CameraState.ERROR_CAMERA_DISABLED -> activity.getString(R.string.camera_disabled)
        CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED -> activity.getString(R.string.camera_do_not_disturb)
        else -> activity.getString(R.string.camera_error, code)
    }
}
