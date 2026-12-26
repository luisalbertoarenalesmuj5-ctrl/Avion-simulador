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

/**
 * Lifecycle-safe Jetpack Compose host for the 60fps OpenGL ES FlightRenderer.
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
                preserveEGLContextOnPause = true
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                viewHolder[0] = this
            }
        }
    )
}
