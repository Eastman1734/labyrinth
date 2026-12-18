package dev.labyrinth.watch

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import labyrinth.core.ChiptuneSynth
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 8-битная тема (меню — 30 с, победная — 20 с). Играет из ГОТОВОГО файла `res/raw/<имя>.wav` — он собран из того же
 * [ChiptuneSynth] (`gradlew :core:renderTheme`, тесты следят, чтобы файл не разошёлся с кодом). Раньше тема считалась на
 * часах при запуске и стартовала через несколько секунд; теперь загрузка — десятки миллисекунд. Расчёт кодом — запасной
 * путь на случай, если файла нет. Играется один раз через AudioTrack в статическом режиме, без зацикливания.
 */
class ThemePlayer(
    private val context: Context,
    private val rawId: Int,
    private val fallback: ChiptuneSynth.Song,
    private val maxMs: Long,
) {
    private val main = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null
    @Volatile private var cancelled = false
    private var started = false

    fun start() {
        if (started) return
        started = true
        cancelled = false
        Thread {
            val pcm = loadBundled() ?: ChiptuneSynth.render(fallback)
            if (!cancelled) main.post { if (!cancelled) play(pcm) }
        }.apply { name = "menu-music"; priority = Thread.MAX_PRIORITY; isDaemon = true }.start()
    }

    /** Разбор WAV, который пишет наш же [ChiptuneSynth.toWav]: заголовок ровно 44 байта, PCM 16 бит моно little-endian. */
    private fun loadBundled(): ShortArray? = try {
        val bytes = context.resources.openRawResource(rawId).use { it.readBytes() }
        val n = (bytes.size - WAV_HEADER) / 2
        ShortArray(n).also { ByteBuffer.wrap(bytes, WAV_HEADER, n * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    } catch (e: Exception) {
        android.util.Log.w("Labyrinth", "готовая тема не загрузилась, считаю кодом: $e")
        null
    }

    private fun play(pcm: ShortArray) {
        try {
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(ChiptuneSynth.SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            t.write(pcm, 0, pcm.size)
            t.setVolume(0.6f)
            t.play()
            track = t
            main.postDelayed({ stop() }, maxMs)
        } catch (e: Exception) {
            android.util.Log.w("Labyrinth", "музыка не запустилась: $e")
        }
    }

    /** Остановить и освободить; можно запустить снова ([start] после [stop] начинает с начала). */
    fun stop() {
        started = false
        cancelled = true
        main.removeCallbacksAndMessages(null)
        track?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        track = null
    }

    private companion object { const val WAV_HEADER = 44 }
}
