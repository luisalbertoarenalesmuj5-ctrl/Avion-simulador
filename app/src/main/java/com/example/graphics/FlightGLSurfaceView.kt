package com.example.graphics

import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

/**
 * Lifecycle-safe Jetpack Compose host for the 60fps OpenGL ES FlightRenderer.
 * Requests 4x MSAA anti-aliasing with automatic fallback so aircraft edges & runway markings render razor-sharp.
 * Supports touch dragging directly on the 3D sky viewport to orbit the exterior camera.
 */
@Composable
fun FlightGLSurfaceView(
    renderer: FlightRenderer,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewHolder = remember { arrayOfNulls<GLSurfaceView>(1) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewHolder[0]?.onResume()
                Lifecycle.Event.ON_PAUSE -> viewHolder[0]?.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewHolder[0]?.onPause()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            object : GLSurfaceView(context) {
                private var lastX = 0f
                private var lastY = 0f

                override fun onTouchEvent(event: MotionEvent): Boolean {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            lastX = event.x
                            lastY = event.y
                            return true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = event.x - lastX
                            val dy = event.y - lastY
                            lastX = event.x
                            lastY = event.y
                            renderer.orbitYawDeg = (renderer.orbitYawDeg + dx * 0.25f) % 360f
                            renderer.orbitPitchDeg = (renderer.orbitPitchDeg + dy * 0.18f).coerceIn(-18f, 40f)
                            return true
                        }
                    }
                    return super.onTouchEvent(event)
                }
            }.apply {
                setEGLContextClientVersion(2)
                setEGLConfigChooser(SafeMsaaConfigChooser())
                preserveEGLContextOnPause = true
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                viewHolder[0] = this
            }
        }
    )
}

/**
 * Selects an RGBA8888 + 24-bit depth (or 16-bit fallback) EGL config with 4x MSAA anti-aliasing,
 * gracefully falling back to 2x MSAA or standard non-MSAA if unsupported by the GPU/emulator.
 */
private class SafeMsaaConfigChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        val candidates = listOf(
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24,
                EGL10.EGL_SAMPLE_BUFFERS, 1,
                EGL10.EGL_SAMPLES, 4,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_SAMPLE_BUFFERS, 1,
                EGL10.EGL_SAMPLES, 2,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_NONE
            )
        )
        val numConfigs = IntArray(1)
        val chosen = arrayOfNulls<EGLConfig>(1)
        for (spec in candidates) {
            if (egl.eglChooseConfig(display, spec, chosen, 1, numConfigs) && numConfigs[0] > 0) {
                val cfg = chosen[0]
                if (cfg != null) return cfg
            }
        }
        error("No compatible OpenGL ES 2.0 EGL config found.")
    }
}
