package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("ViewConstructor")
class FishingGLSurfaceView(
    context: Context,
    val renderer: LowPoly3DRenderer
) : GLSurfaceView(context) {

    private var prevX = 0f
    private var prevY = 0f
    private var activePointerId = MotionEvent.INVALID_POINTER_ID

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val nextDist = renderer.camDistance / detector.scaleFactor
                renderer.camDistance = nextDist.coerceIn(6.5f, 19.0f)
                return true
            }
        }
    )

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                prevX = event.x
                prevY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && activePointerId != MotionEvent.INVALID_POINTER_ID) {
                    val idx = event.findPointerIndex(activePointerId)
                    if (idx >= 0) {
                        val dx = event.getX(idx) - prevX
                        val dy = event.getY(idx) - prevY
                        prevX = event.getX(idx)
                        prevY = event.getY(idx)

                        // Full 360-degree horizontal yaw orbit & clamped pitch
                        renderer.camYawDeg -= dx * 0.35f
                        renderer.camPitchDeg = (renderer.camPitchDeg + dy * 0.25f).coerceIn(8f, 72f)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activePointerId = MotionEvent.INVALID_POINTER_ID
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val pointerIdx = event.actionIndex
                val pointerId = event.getPointerId(pointerIdx)
                if (pointerId == activePointerId) {
                    val newIdx = if (pointerIdx == 0) 1 else 0
                    if (newIdx < event.pointerCount) {
                        prevX = event.getX(newIdx)
                        prevY = event.getY(newIdx)
                        activePointerId = event.getPointerId(newIdx)
                    }
                }
            }
        }
        return true
    }
}

@Composable
fun Fishing3DViewport(
    sceneState: SceneRenderState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val renderer = remember { LowPoly3DRenderer() }
    renderer.sceneState = sceneState

    val glView = remember { FishingGLSurfaceView(context, renderer) }

    DisposableEffect(glView) {
        glView.onResume()
        onDispose {
            glView.onPause()
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier
    )
}
