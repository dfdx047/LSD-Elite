package com.dfdx047.lsdelite.ai_engine

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Difusão de demonstração: parte de ruído gaussiano e "remove ruído" passo a passo em direção
 * a uma composição abstrata derivada do prompt. Permite validar a UI de steps sem o runtime QNN.
 */
class SimulatedDiffusionEngine : DiffusionEngine {
    override val backendName = "Simulado (sem runtime QNN)"
    override val isNative = false
    override val requiresWeights = false

    override suspend fun load(modelDir: File) = Unit

    override fun generate(params: DiffusionParams): Flow<DiffusionEvent> = flow {
        val steps = params.steps
        val size = PREVIEW
        val rnd = Random(params.seed xor params.prompt.hashCode().toLong())
        val target = composeTarget(size, rnd)
        val noise = IntArray(size * size) { Color.rgb(rnd.nextInt(256), rnd.nextInt(256), rnd.nextInt(256)) }
        val frame = IntArray(size * size)

        for (step in 1..steps) {
            val t = step.toFloat() / steps
            val w = t * t * (3 - 2 * t) // smoothstep: remoção de ruído acelera no meio
            for (i in frame.indices) frame[i] = lerpColor(noise[i], target[i], w)
            val preview = Bitmap.createBitmap(frame, size, size, Bitmap.Config.ARGB_8888)
            emit(DiffusionEvent.Step(step, steps, preview))
            delay(90)
        }
        val final = Bitmap.createBitmap(target, size, size, Bitmap.Config.ARGB_8888)
        emit(DiffusionEvent.Done(Bitmap.createScaledBitmap(final, 512, 512, true), params.seed))
    }.flowOn(Dispatchers.Default)

    override suspend fun unload() = Unit

    private fun composeTarget(size: Int, rnd: Random): IntArray {
        val hueA = rnd.nextFloat() * 360f
        val hueB = (hueA + 120f + rnd.nextFloat() * 90f) % 360f
        val blobs = List(5) {
            Triple(rnd.nextFloat(), rnd.nextFloat(), 0.12f + rnd.nextFloat() * 0.25f)
        }
        val freq = 3f + rnd.nextFloat() * 6f
        return IntArray(size * size) { i ->
            val x = (i % size).toFloat() / size
            val y = (i / size).toFloat() / size
            var energy = 0f
            for ((bx, by, r) in blobs) {
                val dx = x - bx
                val dy = y - by
                energy += exp(-(dx * dx + dy * dy) / (r * r))
            }
            val wave = 0.5f + 0.5f * sin(freq * x * 6.28f + cos(freq * y * 6.28f))
            val hue = (hueA + (hueB - hueA) * wave + energy * 40f) % 360f
            val sat = (0.55f + 0.35f * energy).coerceIn(0f, 1f)
            val value = (0.25f + 0.6f * energy.coerceAtMost(1.2f)).coerceIn(0f, 1f)
            Color.HSVToColor(floatArrayOf(if (hue < 0) hue + 360f else hue, sat, value))
        }
    }

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).toInt()
        return Color.rgb(ch(16), ch(8), ch(0))
    }

    private companion object {
        const val PREVIEW = 256
    }
}
