package ai.gradium.phonon.tts

import android.content.Context
import org.json.JSONArray

/** A catalog voice as the settings screen shows it (assets/voices-info.json). */
class VoiceInfo(
    val id: String,
    val name: String,
    val group: String,
    val english: Boolean,
    val gender: String,
    val description: String,
)

object Voices {
    private const val PREFS = "phonon"
    private const val KEY_VOICE = "voice"
    const val FALLBACK = "maeve"

    @Volatile private var cached: List<VoiceInfo>? = null

    fun info(context: Context): List<VoiceInfo> = cached ?: run {
        val list = try {
            val a = JSONArray(context.assets.open("voices-info.json").bufferedReader().readText())
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                VoiceInfo(
                    o.getString("id"), o.getString("name"), o.getString("group"),
                    o.optBoolean("english"), o.optString("gender"), o.optString("description"),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
        cached = list
        list
    }

    /** The voice spoken when an app names none: the one picked in settings. */
    fun default(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_VOICE, FALLBACK) ?: FALLBACK

    private const val KEY_SPEED = "speed"

    /** The speaking rate picked in settings, 1 = normal. */
    fun speed(context: Context): Float =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(KEY_SPEED, 1f)

    fun setSpeed(context: Context, speed: Float) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat(KEY_SPEED, speed).apply()
    }

    fun setDefault(context: Context, id: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_VOICE, id).apply()
    }
}
