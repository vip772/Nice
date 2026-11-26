package com.nice.mm.host.homebar

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import top.yukonga.miuix.kmp.blur.sensor.DeviceTilt

/** Same rotation-vector/smoothing algorithm as miuix, with a retryable session-owned registration. */
@Composable
internal fun rememberHomeBarDeviceTilt(resources: RenderResources, smoothing: Float = 0.15f): State<DeviceTilt> {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val tilt = remember { mutableStateOf(DeviceTilt.Zero) }
    DisposableEffect(context, owner, smoothing) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val observation = if (manager != null && sensor != null) {
            HomeBarTiltObservation(manager, sensor, owner, resources, smoothing) { tilt.value = it }
        } else null
        if (observation != null) {
            resources.observe(observation)
            try { observation.start() } catch (failure: Throwable) {
                try { resources.releaseObserver(observation) } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
                resources.report(failure)
            }
        }
        onDispose {
            if (observation != null) try { resources.releaseObserver(observation) }
            catch (failure: Throwable) { resources.report(failure) }
        }
    }
    return tilt
}

private class HomeBarTiltObservation(
    private val manager: SensorManager,
    private val sensor: Sensor,
    private val owner: LifecycleOwner,
    private val resources: RenderResources,
    private val smoothing: Float,
    private val publish: (DeviceTilt) -> Unit,
) : AutoCloseable, SensorEventListener {
    private val rotationMatrix = FloatArray(9)
    private val orientation = FloatArray(3)
    private var smoothPitch = 0f
    private var smoothRoll = 0f
    private var smoothGravityX = 0f
    private var smoothGravityY = 0f
    private var initialized = false
    private var registered = false
    private var observingLifecycle = false
    private var disposed = false
    private fun active() = !disposed && resources.active()
    private val observer = LifecycleEventObserver { _, event ->
        if (active()) try {
            when (event) {
                Lifecycle.Event.ON_START -> register()
                Lifecycle.Event.ON_STOP -> unregister()
                else -> Unit
            }
        } catch (failure: Throwable) { resources.report(failure) }
    }

    fun start() {
        observingLifecycle = true
        owner.lifecycle.addObserver(observer)
    }

    private fun register() {
        if (!registered && active()) {
            // Mark before the platform call so failure after registration can still be cleaned up.
            registered = true
            if (!manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)) registered = false
        }
    }

    private fun unregister() {
        if (registered) {
            manager.unregisterListener(this)
            registered = false
            initialized = false
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!active() || !registered || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientation)
        val gravityX = -rotationMatrix[6]
        val gravityY = -rotationMatrix[7]
        if (!initialized) {
            smoothPitch = orientation[1]
            smoothRoll = orientation[2]
            smoothGravityX = gravityX
            smoothGravityY = gravityY
            initialized = true
        } else {
            smoothPitch += (orientation[1] - smoothPitch) * smoothing
            smoothRoll += (orientation[2] - smoothRoll) * smoothing
            smoothGravityX += (gravityX - smoothGravityX) * smoothing
            smoothGravityY += (gravityY - smoothGravityY) * smoothing
        }
        publish(DeviceTilt(smoothPitch, smoothRoll, smoothGravityX, smoothGravityY))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun close() {
        disposed = true
        var failure: Throwable? = null
        if (observingLifecycle) try {
            owner.lifecycle.removeObserver(observer)
            observingLifecycle = false
        } catch (problem: Throwable) { failure = problem }
        try { unregister() } catch (problem: Throwable) {
            if (failure == null) failure = problem else failure.addSuppressed(problem)
        }
        failure?.let { throw it }
    }
}
