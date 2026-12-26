package com.damianrdev.sinapsis.ui

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Valor animable que se puede fijar sin suspender (útil desde gestos) y que conserva la velocidad al reanimarse. */
class Anim(private val scope: CoroutineScope, initial: Float) {
    var value by mutableFloatStateOf(initial); private set
    var target by mutableFloatStateOf(initial); private set
    var velocity = 0f; private set
    private var job: Job? = null
    val running get() = job?.isActive == true

    fun snap(v: Float) { job?.cancel(); value = v; target = v; velocity = 0f }

    fun to(t: Float, spec: AnimationSpec<Float> = spring(0.9f, 380f, 0.0005f), v0: Float = velocity, end: (() -> Unit)? = null) {
        job?.cancel()
        target = t
        if (reduceMotion) { snap(t); end?.invoke(); return }
        job = scope.launch {
            animate(value, t, v0, spec) { v, vel -> value = v; velocity = vel }
            velocity = 0f
            end?.invoke()
        }
    }

    companion object { var reduceMotion = false }
}
