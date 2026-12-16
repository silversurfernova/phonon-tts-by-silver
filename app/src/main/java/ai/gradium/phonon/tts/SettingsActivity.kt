package ai.gradium.phonon.tts

import ai.gradium.phonon.engine.ModelState
import ai.gradium.phonon.engine.importFolder
import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * The engine's settings, which the system text-to-speech settings open: a test box, the default
 * voice, and every voice grouped by accent, each with a preview. Tapping a voice makes it the
 * default for every app.
 */
class SettingsActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var testText: EditText
    private lateinit var search: EditText
    private lateinit var list: LinearLayout
    private lateinit var defaultName: TextView
    private lateinit var defaultDesc: TextView
    private lateinit var speakButton: TextView
    private lateinit var shareButton: TextView
    private lateinit var saveButton: TextView
    /** The text being turned into a file, or null. */
    @Volatile private var sharing: String? = null
    /** What to do with that file: save it ([saveMode]) or open the share sheet. */
    @Volatile private var saveMode = false
    private lateinit var chips: LinearLayout
    private var filter = ALL
    @Volatile private var importing: String? = null
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    /** The utterance playing: a voice id, [TEST], or null. */
    private var playing: String? = null
    private val playButtons = mutableMapOf<String, TextView>()
    private var shownSpeakers: List<String>? = null

    private val density by lazy { resources.displayMetrics.density }
    private fun dp(v: Int) = (v * density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(24))
        }

        // Header
        column.addView(text("Silver's Voice", 30f, TEXT, bold = true))
        status = text("", 14f, MUTED).apply { setPadding(0, dp(2), 0, dp(16)) }
        column.addView(status)

        // Try it
        val tryCard = card()
        tryCard.addView(label("TRY IT"))
        testText = EditText(this).apply {
            setText(SAMPLE)
            setTextColor(TEXT)
            setHintTextColor(MUTED)
            textSize = 16f
            minLines = 2
            background = rounded(FIELD, 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        tryCard.addView(testText, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        speakButton = pill("▶  Speak", ACCENT, ON_ACCENT).apply {
            setOnClickListener { toggle(TEST) { speak(testText.text.toString(), Voices.default(this@SettingsActivity), TEST) } }
        }
        shareButton = pill(SHARE_LABEL, FIELD, TEXT).apply {
            setOnClickListener { share(testText.text.toString(), save = false) }
        }
        saveButton = pill(SAVE_LABEL, FIELD, TEXT).apply {
            setOnClickListener { share(testText.text.toString(), save = true) }
        }
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(speakButton, LinearLayout.LayoutParams(0, dp(48), 1f))
        buttons.addView(shareButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) })
        buttons.addView(saveButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) })
        tryCard.addView(buttons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
        column.addView(tryCard, cardParams())

        // Default voice
        val defCard = card()
        defCard.addView(label("DEFAULT VOICE · used by every app"))
        defaultName = text("", 20f, TEXT, bold = true).apply { setPadding(0, dp(6), 0, 0) }
        defaultDesc = text("", 14f, MUTED).apply { setPadding(0, dp(2), 0, 0) }
        defCard.addView(defaultName)
        defCard.addView(defaultDesc)
        column.addView(defCard, cardParams())

        // Speed
        val speedCard = card()
        val speedHead = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        speedHead.addView(label("SPEED"), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val speedValue = text("", 16f, ACCENT, bold = true)
        speedHead.addView(speedValue)
        speedCard.addView(speedHead)
        val steps = ((SPEED_MAX - SPEED_MIN) / SPEED_STEP).toInt()
        fun speedAt(p: Int) = SPEED_MIN + p * SPEED_STEP
        fun showSpeed(v: Float) {
            speedValue.text = "%.2f×".format(v) + when {
                v < 0.99f -> "  slower"
                v > 1.01f -> "  faster"
                else -> "  normal"
            }
        }
        val bar = android.widget.SeekBar(this).apply {
            max = steps
            progress = ((Voices.speed(this@SettingsActivity) - SPEED_MIN) / SPEED_STEP).toInt().coerceIn(0, steps)
            progressTintList = ColorStateList.valueOf(ACCENT)
            thumbTintList = ColorStateList.valueOf(ACCENT)
            progressBackgroundTintList = ColorStateList.valueOf(FIELD)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                    showSpeed(speedAt(p))
                    if (fromUser) Voices.setSpeed(this@SettingsActivity, speedAt(p))
                }
                override fun onStartTrackingTouch(b: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(b: android.widget.SeekBar?) {}
            })
        }
        showSpeed(speedAt(bar.progress))
        speedCard.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(44)).apply { topMargin = dp(6) })
        val scale = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        scale.addView(text("Slower", 12f, MUTED), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        scale.addView(link("Reset") {
            Voices.setSpeed(this, 1f)
            bar.progress = ((1f - SPEED_MIN) / SPEED_STEP).toInt()
        }.apply { textSize = 13f; setPadding(dp(12), 0, dp(12), 0) })
        scale.addView(text("Faster", 12f, MUTED).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        speedCard.addView(scale)
        speedCard.addView(text("Applies to every app. The phone's own speech-rate setting is ignored.", 13f, MUTED).apply { setPadding(0, dp(8), 0, 0) })
        column.addView(speedCard, cardParams())

        // Voices
        column.addView(text("Voices", 22f, TEXT, bold = true).apply { setPadding(dp(4), dp(12), 0, dp(8)) })
        search = EditText(this).apply {
            hint = "Search by name or style (calm, deep, young…)"
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setTextColor(TEXT)
            setHintTextColor(MUTED)
            textSize = 15f
            background = rounded(CARD, 24)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = buildList()
            })
        }
        column.addView(search, MATCH_PARENT, WRAP_CONTENT)
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, dp(4)) }
        column.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(list, MATCH_PARENT, WRAP_CONTENT)

        // More
        column.addView(text("More", 22f, TEXT, bold = true).apply { setPadding(dp(4), dp(20), 0, dp(8)) })
        val more = card()
        more.addView(link("System text-to-speech settings") {
            startActivity(Intent("com.android.settings.TTS_SETTINGS"))
        })
        more.addView(link("Import a model folder") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK)
        })
        more.addView(text(getString(R.string.import_help), 13f, MUTED).apply { setPadding(0, dp(8), 0, 0) })
        column.addView(more, cardParams())

        tts = TextToSpeech(this, { ok ->
            ttsReady = ok == TextToSpeech.SUCCESS
        }, packageName).apply {
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    if (id == SHARE) shareReady() else runOnUiThread { if (playing == id) setPlaying(null) }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == SHARE) shareFailed() else runOnUiThread { if (playing == id) setPlaying(null) }
                }
                override fun onStop(id: String?, interrupted: Boolean) = runOnUiThread { if (playing == id) setPlaying(null) }
            })
        }
        window.decorView.setBackgroundColor(BG)
        // Keeps clear of the status and navigation bars, which the app draws under.
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            isFillViewport = true
            addView(column)
        })
        buildChips()
        showDefault()
        Model.load(this)
        measure()
    }

    /**
     * Local measuring, silent: `am start -n .../.SettingsActivity --es measure "text"` writes
     * the text to a file through the engine, so PhononService logs its timings. Nothing is
     * played. It restarts nothing; run it only while the screen is not in use.
     */
    private fun measure() {
        val text = intent.getStringExtra("measure") ?: return
        thread {
            while (!ttsReady) Thread.sleep(100)
            val out = java.io.File(cacheDir, "measure.wav")
            tts?.synthesizeToFile(text, null, out, "measure")
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onPause() {
        tts?.stop()
        setPlaying(null)
        super.onPause()
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }

    // ---- voices ----

    /** The catalog voices the installed model has. */
    private fun available(): List<VoiceInfo> {
        val speakers = (Model.state as? ModelState.Ready)?.model?.speakers ?: return Voices.info(this)
        return Voices.info(this).filter { it.id in speakers }
    }

    private fun buildChips() {
        chips.removeAllViews()
        for (f in listOf(ALL, BRITISH, AMERICAN, CHARACTERS, OTHER)) {
            val on = f == filter
            chips.addView(pill(f, if (on) ACCENT else CARD, if (on) ON_ACCENT else TEXT).apply {
                textSize = 14f
                setPadding(dp(16), 0, dp(16), 0)
                setOnClickListener { filter = f; buildChips(); buildList() }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(38)).apply { marginEnd = dp(8) })
        }
    }

    private fun matches(v: VoiceInfo): Boolean {
        val byFilter = when (filter) {
            BRITISH -> v.group.startsWith("British")
            AMERICAN -> v.group.startsWith("American")
            CHARACTERS -> v.group == "Characters"
            OTHER -> !v.english
            else -> true
        }
        val q = search.text.toString().trim()
        return byFilter && (q.isEmpty() || listOf(v.name, v.group, v.description).any { it.contains(q, ignoreCase = true) })
    }

    private fun buildList() {
        list.removeAllViews()
        playButtons.clear()
        val chosen = Voices.default(this)
        val shown = available().filter(::matches)
        if (shown.isEmpty()) {
            list.addView(text("No voices match.", 15f, MUTED).apply { setPadding(dp(4), dp(16), 0, dp(16)) })
            return
        }
        var group: String? = null
        var groupCard: LinearLayout? = null
        for (v in shown) {
            if (v.group != group) {
                group = v.group
                val header = if (v.english) v.group else "${v.group} (accent, speaks English)"
                list.addView(label(header.uppercase()).apply { setPadding(dp(4), dp(18), 0, dp(8)) })
                groupCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = rounded(CARD, 16)
                    clipToOutline = true
                }
                list.addView(groupCard, MATCH_PARENT, WRAP_CONTENT)
            } else {
                groupCard!!.addView(View(this).apply { setBackgroundColor(DIVIDER) },
                    LinearLayout.LayoutParams(MATCH_PARENT, 1).apply { marginStart = dp(70) })
            }
            groupCard!!.addView(row(v, v.id == chosen))
        }
    }

    private fun row(v: VoiceInfo, chosen: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(10), dp(12))
            background = ripple(if (chosen) SELECTED else Color.TRANSPARENT, 0)
            setOnClickListener { choose(v) }
        }
        val avatar = TextView(this).apply {
            text = if (chosen) "✓" else v.name.first().uppercase()
            gravity = Gravity.CENTER
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (chosen) ON_ACCENT else Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (chosen) ACCENT else avatarColor(v))
            }
        }
        row.addView(avatar, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(14) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(v.name + if (chosen) "  ·  default" else "", 17f, if (chosen) ACCENT else TEXT, bold = true))
        texts.addView(text(v.description, 13f, MUTED).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val play = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 16f
            setTextColor(TEXT)
            background = ripple(FIELD, 24)
            setOnClickListener { toggle(v.id) { speak(preview(v), v.id, v.id) } }
        }
        playButtons[v.id] = play
        showPlay(v.id)
        row.addView(play, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(8) })
        return row
    }

    private fun avatarColor(v: VoiceInfo) = when {
        v.group == "Characters" -> 0xFF8A6D3B.toInt()
        v.gender == "female" -> 0xFF8E4B6E.toInt()
        else -> 0xFF3F5F8E.toInt()
    }

    private fun preview(v: VoiceInfo): String {
        val typed = testText.text.toString().trim()
        return if (typed.isEmpty() || typed == SAMPLE) "Hi, I'm ${v.name}. In 300 metres, turn right onto Station Road." else typed
    }

    private fun choose(v: VoiceInfo) {
        Voices.setDefault(this, v.id)
        showDefault()
        buildList()
        Toast.makeText(this, "${v.name} is now the default voice", Toast.LENGTH_SHORT).show()
    }

    private fun showDefault() {
        val id = Voices.default(this)
        val v = Voices.info(this).firstOrNull { it.id == id }
        defaultName.text = v?.name ?: id
        defaultDesc.text = listOfNotNull(v?.group, v?.description).joinToString("\n")
    }

    // ---- speaking ----

    private fun toggle(id: String, start: () -> Unit) {
        if (playing == id) {
            tts?.stop()
            setPlaying(null)
        } else {
            start()
        }
    }

    private fun speak(text: String, voice: String, id: String) {
        val t = tts
        if (t == null || !ttsReady) {
            Toast.makeText(this, "The voice is still starting…", Toast.LENGTH_SHORT).show()
            return
        }
        t.voices?.firstOrNull { it.name == "en-$voice" }?.let { t.voice = it }
        setPlaying(id)
        t.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    // ---- sharing the spoken text as an audio file ----

    private fun share(text: String, save: Boolean) {
        val t = tts
        if (text.isBlank()) {
            Toast.makeText(this, "Type something to share first", Toast.LENGTH_SHORT).show()
            return
        }
        if (t == null || !ttsReady) {
            Toast.makeText(this, "The voice is still starting…", Toast.LENGTH_SHORT).show()
            return
        }
        if (sharing != null) return
        sharing = text
        saveMode = save
        (if (save) saveButton else shareButton).text = "Preparing…"
        // the default voice and speed, as Speak uses
        t.voices?.firstOrNull { it.name == "en-${Voices.default(this)}" }?.let { t.voice = it }
        val wav = java.io.File(ShareAudio.dir(this), "voice.wav")
        if (t.synthesizeToFile(text, Bundle(), wav, SHARE) != TextToSpeech.SUCCESS) shareFailed()
    }

    /** The engine finished the WAV: encode it and open the share sheet (off the main thread). */
    private fun shareReady() {
        val text = sharing ?: return
        thread {
            val dir = java.io.File(cacheDir, "shared")
            val wav = java.io.File(dir, "voice.wav")
            val out = java.io.File(dir, ShareAudio.fileName(text))
            val ok = runCatching { ShareAudio.wavToM4a(wav, out) }.isSuccess && out.length() > 0
            wav.delete()
            val saved = if (ok && saveMode) runCatching { saveToMusic(out) }.getOrNull() else null
            runOnUiThread {
                sharing = null
                shareButton.text = SHARE_LABEL
                saveButton.text = SAVE_LABEL
                if (!ok) {
                    Toast.makeText(this, "Couldn't make the audio file", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                if (saveMode) {
                    Toast.makeText(
                        this,
                        if (saved != null) "Saved to Music/Silver's Voice: ${out.name}" else "Couldn't save the file",
                        Toast.LENGTH_LONG
                    ).show()
                    return@runOnUiThread
                }
                val uri = ShareAudio.uri(out)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "audio/mp4"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = android.content.ClipData.newRawUri(out.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, "Share the voice"))
            }
        }
    }

    /** Copies the file into Music/Silver's Voice (shared storage, no permission needed on Android 10+). */
    private fun saveToMusic(file: java.io.File): android.net.Uri? {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Music/Silver's Voice")
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(
                android.provider.MediaStore.Audio.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY), values
            ) ?: return null
            contentResolver.openOutputStream(uri)?.use { o -> file.inputStream().use { it.copyTo(o) } }
            values.clear()
            values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            return uri
        }
        // Android 7-9: the app's own Music folder (no storage permission asked for)
        val dir = getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC) ?: return null
        val dest = java.io.File(dir, file.name)
        file.copyTo(dest, overwrite = true)
        return android.net.Uri.fromFile(dest)
    }

    private fun shareFailed() = runOnUiThread {
        sharing = null
        shareButton.text = SHARE_LABEL
        saveButton.text = SAVE_LABEL
        Toast.makeText(this, "Couldn't make the audio file", Toast.LENGTH_SHORT).show()
    }

    private fun setPlaying(id: String?) {
        val was = playing
        playing = id
        was?.let(::showPlay)
        id?.let(::showPlay)
        speakButton.text = if (playing == TEST) "■  Stop" else "▶  Speak"
    }

    private fun showPlay(id: String) {
        playButtons[id]?.text = if (playing == id) "■" else "▶"
    }

    // ---- status and import ----

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val tree = data?.data
        if (requestCode != PICK || resultCode != RESULT_OK || tree == null) return
        importing = getString(R.string.importing)
        refresh()
        thread {
            val error = try {
                Model.install(this) { into ->
                    importFolder(contentResolver, tree, into, FILES, VOICE_DIRS) { name ->
                        importing = getString(R.string.copying, name)
                        runOnUiThread(::refresh)
                    }
                }
                Model.await(this)
                null
            } catch (e: Exception) {
                e.message ?: e.toString()
            }
            importing = null
            runOnUiThread {
                refresh()
                if (error != null) status.text = getString(R.string.import_failed, error)
            }
        }
    }

    private fun refresh() {
        val s = Model.state
        status.text = importing ?: when (s) {
            is ModelState.NotInstalled -> getString(R.string.not_installed)
            is ModelState.Loading -> "● Starting the voice…"
            is ModelState.Failed -> getString(R.string.load_failed, s.message)
            is ModelState.Ready -> "● Ready  ·  ${available().size} voices  ·  works offline"
        }
        status.setTextColor(if (s is ModelState.Ready && importing == null) READY else MUTED)
        val speakers = (s as? ModelState.Ready)?.model?.speakers
        if (speakers != shownSpeakers || list.childCount == 0) {
            shownSpeakers = speakers
            buildList()
        }
        if (s is ModelState.Loading || importing != null) status.postDelayed(::refresh, 500)
    }

    // ---- view helpers ----

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun label(s: String) = text(s, 12f, MUTED, bold = true).apply { letterSpacing = 0.08f }

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun ripple(color: Int, radiusDp: Int): Drawable =
        RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), rounded(color, radiusDp), rounded(Color.WHITE, radiusDp))

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(CARD, 16)
        setPadding(dp(16), dp(14), dp(16), dp(16))
    }

    private fun cardParams() = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) }

    private fun pill(s: String, bg: Int, fg: Int) = TextView(this).apply {
        text = s
        gravity = Gravity.CENTER
        textSize = 16f
        setTextColor(fg)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        background = ripple(bg, 24)
    }

    private fun link(s: String, onClick: () -> Unit) = text(s, 16f, ACCENT).apply {
        setPadding(0, dp(10), 0, dp(10))
        setOnClickListener { onClick() }
    }

    private companion object {
        const val PICK = 1
        const val TEST = "__test__"
        const val SHARE = "__share__"
        const val SHARE_LABEL = "⤴  Share"
        const val SAVE_LABEL = "⤓  Save"

        const val ALL = "All"
        const val BRITISH = "British"
        const val AMERICAN = "American"
        const val CHARACTERS = "Characters"
        const val OTHER = "Other accents"

        const val SPEED_MIN = 0.5f
        const val SPEED_MAX = 2.0f
        const val SPEED_STEP = 0.05f

        const val SAMPLE = "In 300 metres, turn right onto Station Road. Then continue straight for 2 kilometres, and your destination will be on the left."

        val BG = 0xFF0B0C10.toInt()
        val CARD = 0xFF17191F.toInt()
        val FIELD = 0xFF23262E.toInt()
        val SELECTED = 0xFF1C2A45.toInt()
        val DIVIDER = 0xFF262932.toInt()
        val TEXT = 0xFFECEDF2.toInt()
        val MUTED = 0xFF9097A3.toInt()
        val ACCENT = 0xFF8AB4FF.toInt()
        val ON_ACCENT = 0xFF0B1A33.toInt()
        val READY = 0xFF7BD88F.toInt()

        /** What a checkpoint folder holds, as android/README.md lists it. */
        val FILES = setOf("config.json", "tokenizer.json", "model.q8.gguf", "model.safetensors", "default-voice.safetensors")
        val VOICE_DIRS = setOf("voices", "embeddings")
    }
}
