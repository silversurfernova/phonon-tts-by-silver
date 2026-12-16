package ai.gradium.phonon.tts

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/** Spoken text shared as an audio file: the engine's WAV turned into a small .m4a (AAC). */
object ShareAudio {
    const val AUTHORITY = "io.github.silversurfernova.voice.share"

    /** Folder of the file being shared; emptied before each new one. */
    fun dir(context: Context) = File(context.cacheDir, "shared").apply {
        mkdirs()
        listFiles()?.forEach { it.delete() }
    }

    fun uri(file: File): Uri = Uri.parse("content://$AUTHORITY/${Uri.encode(file.name)}")

    /** "Silver's Voice - first words of the text.m4a" */
    fun fileName(text: String): String {
        val words = text.replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim()
            .split(Regex("\\s+")).take(6).joinToString(" ").take(40).trim()
        return if (words.isEmpty()) "Silver's Voice.m4a" else "Silver's Voice - $words.m4a"
    }

    /** Encodes a 16-bit PCM WAV as AAC-LC in an MP4 container. */
    fun wavToM4a(wav: File, out: File) {
        val bytes = wav.readBytes()
        fun le16(p: Int) = (bytes[p].toInt() and 0xff) or ((bytes[p + 1].toInt() and 0xff) shl 8)
        fun le32(p: Int) = le16(p) or (le16(p + 2) shl 16)

        var rate = 24000
        var channels = 1
        var dataOff = -1
        var dataLen = 0
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val len = le32(pos + 4)
            if (id == "fmt ") {
                channels = le16(pos + 10)
                rate = le32(pos + 12)
            } else if (id == "data") {
                dataOff = pos + 8
                // a streamed WAV may carry a placeholder length: take what is there
                dataLen = if (len <= 0 || len > bytes.size - dataOff) bytes.size - dataOff else len
                break
            }
            pos += 8 + len + (len and 1)
        }
        require(dataOff > 0 && dataLen > 0) { "no audio in the engine's output" }

        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val frame = 2 * channels
        val bytesPerSec = rate.toLong() * frame
        val info = MediaCodec.BufferInfo()
        var track = -1
        var read = 0
        var inputDone = false
        try {
            while (true) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!
                        buf.clear()
                        var n = minOf(buf.remaining(), dataLen - read)
                        n -= n % frame
                        val pts = read * 1_000_000L / bytesPerSec
                        if (n <= 0) {
                            codec.queueInputBuffer(i, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            buf.put(bytes, dataOff + read, n)
                            codec.queueInputBuffer(i, 0, n, pts, 0)
                            read += n
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                } else if (o >= 0) {
                    val ob = codec.getOutputBuffer(o)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && track >= 0) {
                        ob.position(info.offset)
                        ob.limit(info.offset + info.size)
                        muxer.writeSampleData(track, ob, info)
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            runCatching { if (track >= 0) muxer.stop() }
            muxer.release()
        }
    }
}

/** Hands the shared file to the app the user picks, read-only, for that share only. */
class ShareProvider : ContentProvider() {
    override fun onCreate() = true

    private fun file(uri: Uri): File? {
        val dir = File(context!!.cacheDir, "shared").canonicalFile
        val f = File(dir, uri.lastPathSegment ?: return null).canonicalFile
        return f.takeIf { it.parentFile == dir && it.isFile }
    }

    override fun getType(uri: Uri) = "audio/mp4"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val f = file(uri) ?: throw java.io.FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? {
        val f = file(uri) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(cols, 1).apply {
            addRow(cols.map { if (it == OpenableColumns.SIZE) f.length() else if (it == OpenableColumns.DISPLAY_NAME) f.name else null })
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
