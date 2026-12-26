package ai.gradium.phonon.tts

import android.content.Context

/**
 * Smooth speech on phones too slow for real time (the Galaxy J7 makes a second of speech in about
 * 2.7). Learns from each sentence how slow this phone is (time to make / length of the audio) and
 * how long speech is per character, then holds back just enough audio that what is still being
 * made keeps up with playback: with speech made r times slower than it plays and a sentence of
 * length a, playing can start once a(1 - 1/r) is ready. Phones that keep up hold nothing.
 */
object Smooth {
    private fun prefs(c: Context) = c.getSharedPreferences("smooth", Context.MODE_PRIVATE)

    /** Milliseconds of audio to hold before playing [chars] characters; 0 when this phone keeps up. */
    fun holdMs(c: Context, chars: Int): Double {
        val p = prefs(c)
        val rtf = p.getFloat("rtf", 0f).toDouble()
        if (rtf <= 1.05) return 0.0
        val audio = chars * p.getFloat("msPerChar", 75f)
        return audio * (1 - 1 / rtf) * 1.15 + 250   // a little margin: sentences vary
    }

    /** Remember how one sentence went (a moving average, so one odd sentence doesn't swing it). */
    fun learn(c: Context, chars: Int, totalMs: Double, audioMs: Double) {
        if (audioMs < 400 || chars < 4) return
        val p = prefs(c)
        val rtf = (totalMs / audioMs).toFloat()
        val mpc = (audioMs / chars).toFloat()
        val oldRtf = p.getFloat("rtf", 0f)
        val oldMpc = p.getFloat("msPerChar", 0f)
        p.edit()
            .putFloat("rtf", if (oldRtf == 0f) rtf else oldRtf * 0.7f + rtf * 0.3f)
            .putFloat("msPerChar", if (oldMpc == 0f) mpc else oldMpc * 0.7f + mpc * 0.3f)
            .apply()
    }
}
