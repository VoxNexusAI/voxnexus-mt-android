package ai.voxnexus.mt.demo.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Where the audio of a hold comes from: 16 kHz mono samples in -1..1. Used from the speech thread only. */
interface AudioSource {
    /** Starts capturing; throws [MicException] when the microphone cannot be used. */
    fun open()

    /** Blocks for the next samples; returns how many were written to [buf], or -1 when the source has ended. */
    fun read(buf: FloatArray): Int

    /** Stops capturing; safe to call more than once. */
    fun close()
}

/** The microphone could not be opened or stopped delivering audio (no permission, used by another app). */
class MicException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * The microphone through AudioRecord, tuned for speech recognition. MainActivity checks RECORD_AUDIO before a hold
 * starts; the audio stays in memory and goes to the recognizer only.
 */
class MicSource : AudioSource {
    private var record: AudioRecord? = null
    private var pcm = ShortArray(0)

    @SuppressLint("MissingPermission")
    override fun open() {
        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) throw MicException("16 kHz mono input is not available ($min)")
        // room for a few seconds: the recognizer may still be loading while the first words come in
        val bytes = maxOf(min, BUFFER_SECONDS * SAMPLE_RATE * 2)
        val r = try {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bytes)
                .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setPrivacySensitive(true) }
                .build()
        } catch (e: Exception) {
            throw MicException("cannot open the microphone", e)
        }
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            throw MicException("the microphone is not available")
        }
        try {
            r.startRecording()
        } catch (e: IllegalStateException) {
            r.release()
            throw MicException("cannot start recording", e)
        }
        if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            r.release()
            throw MicException("the microphone is in use")
        }
        record = r
    }

    override fun read(buf: FloatArray): Int {
        val r = record ?: return -1
        if (pcm.size < buf.size) pcm = ShortArray(buf.size)
        val n = r.read(pcm, 0, buf.size)
        if (n < 0) throw MicException("recording failed ($n)")
        for (i in 0 until n) buf[i] = pcm[i] / 32768f
        return n
    }

    override fun close() {
        record?.let {
            runCatching { it.stop() }
            it.release()
        }
        record = null
    }

    private companion object {
        const val BUFFER_SECONDS = 4
    }
}

/**
 * A 16-bit PCM WAV file at 16 kHz, mono, read as fast as the recognizer takes it. Debug builds use it to run speech
 * cases without speaking (TranslateViewModel.runSpeech).
 */
class WavSource(private val file: File) : AudioSource {
    private var raf: RandomAccessFile? = null
    private var left = 0L
    private var bytes = ByteArray(0)

    override fun open() {
        val f = RandomAccessFile(file, "r")
        try {
            left = dataChunk(f)
        } catch (e: IOException) {
            f.close()
            throw e
        }
        raf = f
    }

    /** Checks the format, positions [f] at the samples and returns their size in bytes. */
    private fun dataChunk(f: RandomAccessFile): Long {
        val header = ByteArray(12)
        f.readFully(header)
        if (String(header, 0, 4, Charsets.US_ASCII) != "RIFF" || String(header, 8, 4, Charsets.US_ASCII) != "WAVE") {
            throw IOException("${file.name} is not a WAV file")
        }
        var fmtOk = false
        while (true) {
            val chunk = ByteArray(8)
            f.readFully(chunk)
            val id = String(chunk, 0, 4, Charsets.US_ASCII)
            val size = ByteBuffer.wrap(chunk, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
            when (id) {
                "fmt " -> {
                    val fmt = ByteArray(size.toInt())
                    f.readFully(fmt)
                    val b = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                    val encoding = b.getShort(0).toInt()
                    val channels = b.getShort(2).toInt()
                    val rate = b.getInt(4)
                    val bits = b.getShort(14).toInt()
                    if (encoding != 1 || channels != 1 || rate != SAMPLE_RATE || bits != 16) {
                        throw IOException("${file.name}: need 16-bit PCM, mono, $SAMPLE_RATE Hz")
                    }
                    fmtOk = true
                }
                "data" -> {
                    if (!fmtOk) throw IOException("${file.name}: data before fmt")
                    return minOf(size, f.length() - f.filePointer)
                }
                else -> f.seek(f.filePointer + size + (size and 1))
            }
        }
    }

    override fun read(buf: FloatArray): Int {
        val f = raf ?: return -1
        if (left <= 0) return -1
        val n = minOf(buf.size.toLong(), left / 2).toInt()
        if (n <= 0) return -1
        if (bytes.size < n * 2) bytes = ByteArray(n * 2)
        f.readFully(bytes, 0, n * 2)
        left -= n * 2
        val b = ByteBuffer.wrap(bytes, 0, n * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) buf[i] = b.getShort(i * 2) / 32768f
        return n
    }

    override fun close() {
        raf?.close()
        raf = null
    }
}
