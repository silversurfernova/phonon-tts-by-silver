package ai.gradium.phonon.tts

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale
import sonic.Sonic
import kotlin.math.roundToInt

/**
 * Phonon as a system text-to-speech engine. Android calls [onSynthesizeText] on one thread, one
 * request at a time, and [onStop] from another to cut the current one short.
 *
 * Android voices are named `<language>-<speaker>`: every checkpoint voice in every language the
 * checkpoint speaks.
 */
class PhononService : TextToSpeechService() {
    @Volatile private var stopped = false
    @Volatile private var language: String? = null

    override fun onCreate() {
        super.onCreate()
        Model.load(this)
    }

    // Answered from the installed files, without waiting for the model to load.
    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int {
        val code = Model.code(lang) ?: return TextToSpeech.LANG_NOT_SUPPORTED
        if (!Model.installed(this)) return TextToSpeech.LANG_MISSING_DATA
        // The checkpoints have no regional variants, so a country never matches more closely.
        return if (code in Model.languages(this)) TextToSpeech.LANG_AVAILABLE else TextToSpeech.LANG_NOT_SUPPORTED
    }

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int {
        val result = onIsLanguageAvailable(lang, country, variant)
        if (result >= TextToSpeech.LANG_AVAILABLE) language = Model.code(lang)
        return result
    }

    override fun onGetLanguage(): Array<String> {
        val code = language ?: Model.languages(this).firstOrNull() ?: return arrayOf("", "", "")
        return arrayOf(Locale.forLanguageTag(code).isO3Language, "", "")
    }

    override fun onGetVoices(): List<Voice> {
        val model = Model.await(this) ?: return emptyList()
        return model.languages.flatMap { lang -> speakers(model).map { voice(lang, it) } }
    }

    override fun onIsValidVoiceName(voiceName: String?): Int =
        if (parse(voiceName) != null) TextToSpeech.SUCCESS else TextToSpeech.ERROR

    override fun onLoadVoice(voiceName: String?): Int = onIsValidVoiceName(voiceName)

    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? {
        val code = Model.code(lang) ?: return null
        val model = Model.await(this) ?: return null
        if (code !in model.languages) return null
        return name(code, chosen(model) ?: NO_SPEAKER)
    }

    override fun onStop() {
        stopped = true
    }

    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        stopped = false
        val model = Model.await(this)
        if (model == null) {
            fail(callback, TextToSpeech.ERROR_NOT_INSTALLED_YET)
            return
        }
        // A voice the request names wins; otherwise its language, spoken by the default voice.
        val (lang, speaker) = parse(request.voiceName)
            ?: Model.code(request.language)?.takeIf { it in model.languages }?.let { it to chosen(model) }
            ?: run {
                fail(callback, TextToSpeech.ERROR_INVALID_REQUEST)
                return
            }
        // British spellings the model reads badly; the US spelling sounds the same.
        val text = clean(request.charSequenceText?.toString().orEmpty())
            .replace(Regex("(?i)\\b(kilo|centi|milli)?metre(s?)\\b")) { m ->
                val g = m.groupValues
                val w = g[1] + "meter" + g[2]
                if (m.value[0].isUpperCase()) w.replaceFirstChar { it.uppercaseChar() } else w
            }
        if (callback.start(SAMPLE_RATE, AudioFormat.ENCODING_PCM_16BIT, 1) != TextToSpeech.SUCCESS) return
        if (text.isBlank()) {
            callback.done()
            return
        }
        val max = callback.maxBufferSize
        // Whether Android still takes audio: it stops taking it once this request is stopped.
        fun send(pcm: FloatArray): Boolean {
            val bytes = pcm16(pcm)
            var at = 0
            while (at < bytes.size) {
                val n = minOf(max, bytes.size - at)
                if (callback.audioAvailable(bytes, at, n) != TextToSpeech.SUCCESS) return false
                at += n
            }
            return true
        }
        // Slow phones make speech slower than it plays: hold back just enough that the rest keeps
        // up, so it plays in one go instead of stuttering. 0 on phones that keep up (no wait).
        val hold = Smooth.holdMs(this, text.length)
        val held = ArrayList<FloatArray>()
        var heldMs = 0.0
        var playing = hold <= 0.0
        var playAt = -1L   // when playback started, for the log
        fun out(pcm: FloatArray): Boolean {
            if (playing) return send(pcm)
            held += pcm
            heldMs += pcm.size * 1000.0 / SAMPLE_RATE
            if (heldMs < hold) return true
            playing = true
            playAt = System.nanoTime()
            for (p in held) if (!send(p)) return false
            held.clear()
            return true
        }
        val rate = rateFor(request.speechRate)
        val stretch = if (kotlin.math.abs(rate - 1f) < 0.01f) null else Sonic(SAMPLE_RATE, 1).apply { speed = rate }
        try {
            val t0 = System.nanoTime()
            var first = -1L
            var samples = 0L
            synchronized(model) {
                model.tts.setLanguage(lang)
                speaker?.let { model.tts.setVoice(it) }
                model.tts.speak(text) { pcm ->
                    if (first < 0) first = System.nanoTime() - t0
                    samples += pcm.size
                    !stopped && out(stretch?.let { it.writeFloatToStream(pcm, pcm.size); drain(it) } ?: pcm)
                }
            }
            stretch?.let { if (!stopped) { it.flushStream(); out(drain(it)) } }
            if (!stopped && !playing) { playAt = System.nanoTime(); for (p in held) if (!send(p)) break }   // shorter than guessed
            val total = (System.nanoTime() - t0) / 1e6
            val audio = samples * 1000.0 / SAMPLE_RATE
            Log.i(TAG, "voice=${speaker ?: "default"} speed=%.2f first audio %.0f ms, total %.0f ms, audio %.0f ms, RTF %.3f, held %.0f ms, playing from %.0f ms: %s"
                .format(rate, first / 1e6, total, audio, if (audio > 0) total / audio else 0.0, hold.coerceAtLeast(0.0),
                    if (playAt > 0) (playAt - t0) / 1e6 else first / 1e6, text))
            if (!stopped) Smooth.learn(this, text.length, total, audio)
            callback.done()
        } catch (e: Exception) {
            Log.e(TAG, "synthesis failed", e)
            fail(callback, TextToSpeech.ERROR_SYNTHESIS)
        }
    }

    /** What Sonic has ready, taken out of it. */
    private fun drain(s: Sonic): FloatArray {
        val out = FloatArray(s.samplesAvailable())
        if (out.isNotEmpty()) s.readFloatFromStream(out, out.size)
        return out
    }

    /** Android only tells the app about an error once the request is done. */
    private fun fail(callback: SynthesisCallback, code: Int) {
        callback.error(code)
        callback.done()
    }

    /**
     * Text copied from web pages and AI answers carries invisible characters where links and
     * citations were (zero-width spaces, object placeholders) and runs of spaces; the model reads
     * a gap like that as a pause with a stray noise in it. Odd spaces become plain ones, runs of
     * spaces collapse to one, and a space before punctuation goes.
     */
    private fun clean(text: String): String = text
        .replace(Regex("[\\u200B-\\u200D\\u2060\\uFEFF\\uFFFC\\uFFFD\\u00AD]"), "")
        .replace(Regex("[\\u00A0\\u1680\\u2000-\\u200A\\u202F\\u205F\\u3000\\t]"), " ")
        .replace(Regex("\\(\\s*\\)|\\[\\s*\\]"), "")
        .replace(Regex(" *(\\r?\\n) *"), "$1")
        .replace(Regex(" {2,}"), " ")
        .replace(Regex(" +([.,;:!?)])"), "$1")
        .trim()

    /**
     * The speaking rate: the one picked in settings. A request carries the system's default
     * speech rate unless the app set its own; that default is ignored, so Phonon's slider is the
     * one place for speed (a phone left at 1.55x read 1.55x with the slider at 1). A rate an app
     * set itself (a reader's speed button) still multiplies it, 100 being normal. Sonic changes
     * the tempo of the finished audio and keeps the pitch; the model's own duration_delta moves
     * it only ~13%.
     */
    private fun rateFor(speechRate: Int): Float {
        val system = try {
            android.provider.Settings.Secure.getInt(contentResolver, "tts_default_rate", 100)
        } catch (e: Exception) {
            100
        }
        val app = if (speechRate <= 0 || speechRate == system) 1f else speechRate / 100f
        return (Voices.speed(this) * app).coerceIn(0.25f, 4f)
    }

    /** The default voice picked in settings, if the model has it, else the checkpoint's. */
    private fun chosen(model: Loaded): String? =
        Voices.default(this).takeIf { it in model.speakers } ?: model.defaultSpeaker

    /** The speakers to offer: the checkpoint's voices, or one stand-in when it has none. */
    private fun speakers(model: Loaded) = model.speakers.ifEmpty { listOf(NO_SPEAKER) }

    private fun name(lang: String, speaker: String) = "$lang-$speaker"

    private fun voice(lang: String, speaker: String) = Voice(
        name(lang, speaker), Locale.forLanguageTag(lang), Voice.QUALITY_HIGH, Voice.LATENCY_LOW, false, emptySet(),
    )

    /** A voice name as [name] writes it, to its language and speaker, or null if not ours. */
    private fun parse(voiceName: String?): Pair<String, String?>? {
        val (lang, speaker) = voiceName?.split('-', limit = 2)?.takeIf { it.size == 2 } ?: return null
        val model = Model.await(this) ?: return null
        if (lang !in model.languages || speaker !in speakers(model)) return null
        return lang to speaker.takeIf { it in model.speakers }
    }

    private companion object {
        const val TAG = "PhononService"

        /** What ptts.h hands out: 24 kHz mono. */
        const val SAMPLE_RATE = 24000

        /** The voice name's speaker part for a checkpoint without voices. */
        const val NO_SPEAKER = "default"

        /** Floats in [-1, 1] to little-endian 16-bit PCM. */
        fun pcm16(pcm: FloatArray): ByteArray {
            val out = ByteArray(pcm.size * 2)
            for (i in pcm.indices) {
                val s = (pcm[i].coerceIn(-1f, 1f) * 32767f).roundToInt()
                out[2 * i] = s.toByte()
                out[2 * i + 1] = (s shr 8).toByte()
            }
            return out
        }
    }
}
