package com.damianrdev.sinapsis.fx

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

/**
 * Inclinación normalizada (−1..1) relativa a cómo se viene sosteniendo el teléfono: la referencia
 * se corre lentamente, así la escena siempre vuelve al centro. Si el teléfono está quieto no publica
 * cambios y por lo tanto no se redibuja nada.
 */
class Tilt(ctx: Context) : SensorEventListener {
    var x by mutableFloatStateOf(0f); private set
    var y by mutableFloatStateOf(0f); private set
    var strength = 0.6f

    private val sm = ctx.getSystemService(SensorManager::class.java)
    private val sensor = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val rot = FloatArray(9)
    private val ori = FloatArray(3)
    private var refX = Float.NaN; private var refY = 0f
    private var fx = 0f; private var fy = 0f

    fun start() {
        if (strength <= 0.01f) { x = 0f; y = 0f; return }
        refX = Float.NaN
        sensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }
    fun stop() = sm.unregisterListener(this)

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rot, e.values)
        SensorManager.getOrientation(rot, ori)
        val roll = ori[2]; val pitch = ori[1]
        if (refX.isNaN()) { refX = roll; refY = pitch }
        var dx = roll - refX
        if (abs(dx) > 2.5f) { refX = roll; dx = 0f }
        val dy = pitch - refY
        refX += dx * 0.012f; refY += dy * 0.012f
        val tx = (dx / 0.45f).coerceIn(-1f, 1f) * strength
        val ty = (-dy / 0.45f).coerceIn(-1f, 1f) * strength
        fx += (tx - fx) * 0.18f; fy += (ty - fy) * 0.18f
        if (abs(fx - x) > 0.0035f || abs(fy - y) > 0.0035f) { x = fx; y = fy }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
}
