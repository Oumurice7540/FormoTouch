package com.formotouch.app.ui.components

import android.util.Log
import android.hardware.camera2.CameraCharacteristics
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.compose.ui.layout.onSizeChanged
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.formotouch.app.model.FormoTouchUiState
import com.formotouch.app.model.NormalizedPoint
import com.formotouch.app.vision.CoordinateMapper
import com.formotouch.app.vision.DualTrackAnalyzer
import java.util.concurrent.Executors

private const val TAG = "FormoTouch.Camera"

/**
 * Hosts the rear CameraX PreviewView (FILL_CENTER) synchronized with 720p ImageAnalysis
 * (STRATEGY_KEEP_ONLY_LATEST, RGBA_8888) and overlays the Debug/Guidance Canvas cleanly on top.
 */
@androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
@Composable
fun CameraPreviewSection(
    uiState: FormoTouchUiState,
    analyzer: DualTrackAnalyzer,
    onTapNormalized: (NormalizedPoint) -> Unit,
    onCameraError: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val previewView = remember {
        PreviewView(context).apply {
            // COMPATIBLE (TextureView) ensures clean Compose overlay compositing & real-device screenshots
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner, analyzer) {
        var disposed = false
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        cameraProviderFuture.addListener(
            {
                if (disposed) return@addListener
                try {
                    val cameraProvider = cameraProviderFuture.get()

                    // Match 16:9 aspect ratio on BOTH Preview and ImageAnalysis so CoordinateMapper
                    // matches PreviewView(FILL_CENTER) pixel-for-pixel with zero bounding-box drift.
                    val previewResolutionSelector = ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                        .build()

                    val analysisResolutionSelector = ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(1280, 720),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                            )
                        )
                        .build()

                    val preview = Preview.Builder()
                        .setResolutionSelector(previewResolutionSelector)
                        .build()
                        .also { it.surfaceProvider = previewView.surfaceProvider }

                    val imageAnalysis = ImageAnalysis.Builder()
                        .setResolutionSelector(analysisResolutionSelector)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build()
                        .also { it.setAnalyzer(analysisExecutor, analyzer) }

                    cameraProvider.unbindAll()
                    val camera=cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageAnalysis
                    )
                    analyzer.focalRatio = runCatching {
                        val info=Camera2CameraInfo.from(camera.cameraInfo)
                        val sensor=info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                        val focal=info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
                        if(sensor!=null && focal!=null) focal/maxOf(sensor.width,sensor.height) else 0f
                    }.getOrDefault(0f)
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to bind CameraX use cases", t)
                    if (!disposed) onCameraError("相機啟動失敗，請關閉其他相機程式或改用離線練習模式")
                }
            },
            mainExecutor
        )

        onDispose {
            disposed = true
            try {
                if (cameraProviderFuture.isDone) {
                    cameraProviderFuture.get().unbindAll()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Camera unbind warning: ${t.message}")
            }
            analysisExecutor.shutdown()
        }
    }

    Box(
        modifier = modifier.onSizeChanged {
            if (it.width>0 && it.height>0) analyzer.previewAspect=it.width.toFloat()/it.height
        }.pointerInput(
            uiState.telemetry.uprightWidth,
            uiState.telemetry.uprightHeight,
            uiState.selectedTargetId
        ) {
            detectTapGestures { offset ->
                val mapper = CoordinateMapper(
                    imageWidth = uiState.telemetry.uprightWidth,
                    imageHeight = uiState.telemetry.uprightHeight,
                    canvasWidth = size.width.toFloat(),
                    canvasHeight = size.height.toFloat(),
                    scaleMode = CoordinateMapper.ScaleMode.FILL_CENTER
                )
                mapper.toNormalized(offset.x, offset.y)?.let(onTapNormalized)
            }
        }
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        DebugOverlayCanvas(
            uiState = uiState,
            onDisplay = { time,predicted -> analyzer.performance.draw(time,android.os.SystemClock.uptimeMillis(),predicted) },
            modifier = Modifier.fillMaxSize()
        )
    }
}
