package com.jeiel85.kkakkung.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** Soft plucked notes, a wooden knock and a singing bowl, made here instead of shipped as files. */
class Sound(context: Context) {
    var on = true
    private val pool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val dir = context.cacheDir
    @Volatile private var notes = emptyList<Int?>()
    @Volatile private var tok: Int? = null
    @Volatile private var bowl: Int? = null

    init {
        // Making the waves takes seconds on a slow phone, so the game starts without waiting for them.
        thread(name = "sound", priority = Thread.MIN_PRIORITY) {
            tok = load("tok-v1", .25) { t -> (sin(2 * PI * 330 * t) * exp(-28 * t) + .5 * sin(2 * PI * 520 * t) * exp(-45 * t)) * (t / .002).coerceAtMost(1.0) * .6 }
            notes = SCALE.mapIndexed { i, semis -> val w = 2 * PI * 262 * 2.0.pow(semis / 12.0); load("lamp-v1-$i", .9) { t -> (sin(w * t) * exp(-5 * t) + .4 * sin(2 * w * t) * exp(-8 * t) + .15 * sin(3 * w * t) * exp(-13 * t)) * (t / .004).coerceAtMost(1.0) * .5 } }
            // Two nearly equal tones beat against each other, which makes a bowl sing.
            bowl = load("bowl-v1", 5.0) { t -> listOf(196.0 to .5, 197.1 to .4, 529.0 to .22, 531.3 to .16, 1010.0 to .07).withIndex().sumOf { (i, p) -> p.second * sin(2 * PI * p.first * t) * exp(-(.7 + i * .25) * t) } * (t / .02).coerceAtMost(1.0) * .7 }
        }
    }

    /** The [n]th jar filled: the notes climb the scale and turn back at the top. */
    fun place(n: Int) { val top = SCALE.size - 1; val k = n.mod(2 * top); play(notes.getOrNull(if (k > top) 2 * top - k else k), .3f) }
    fun tok(volume: Float = .3f) = play(tok, volume)
    fun bowl() = play(bowl, .8f)
    fun release() = pool.release()

    private fun play(id: Int?, volume: Float) { if (on && id != null) pool.play(id, volume, volume, 1, 0, 1f) }

    private fun load(name: String, seconds: Double, wave: (Double) -> Double): Int? = try {
        val file = File(dir, "$name.wav"); val n = (RATE * seconds).toInt()
        // Written once and kept; a half-written file from a killed app never gets the final name.
        if (!file.exists()) {
            val part = File.createTempFile(name, ".part", dir)
            DataOutputStream(part.outputStream().buffered()).use { o ->
                fun le(v: Int, bytes: Int) = repeat(bytes) { o.write(v shr (8 * it)) }
                o.writeBytes("RIFF"); le(36 + n * 2, 4); o.writeBytes("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(RATE, 4); le(RATE * 2, 4); le(2, 2); le(16, 2); o.writeBytes("data"); le(n * 2, 4)
                for (i in 0 until n) le((wave(i / RATE.toDouble()).coerceIn(-1.0, 1.0) * ((n - i) / 2000.0).coerceAtMost(1.0) * 32000).toInt(), 2)
            }
            if (!part.renameTo(file)) throw IOException("cannot rename $part")
        }
        pool.load(file.path, 1)
    } catch (e: IOException) { Log.w("Kkakkung", "no sound: $name could not be written", e); null }

    private companion object { const val RATE = 22050; val SCALE = listOf(0, 2, 5, 7, 9, 12, 14, 17, 19) }
}
