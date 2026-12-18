package de.senofo.transkript

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Nimmt 16 kHz mono PCM auf und liefert WAV-Bytes. Max. 2 Minuten. */
class Recorder {
    companion object { const val RATE = 16000; const val MAX_BYTES = RATE * 2 * 120 }
    private var rec: AudioRecord? = null
    private var thread: Thread? = null
    private val pcm = ByteArrayOutputStream()
    @Volatile private var running = false
    @Volatile var level = 0f

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = try { AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192)) } catch (e: Exception) { return false }
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); return false }
        try { r.startRecording() } catch (e: Exception) { r.release(); return false }
        if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) { r.release(); return false }
        pcm.reset(); rec = r; running = true
        thread = Thread {
            val buf = ByteArray(4096)
            while (running) {
                val n = try { r.read(buf, 0, buf.size) } catch (e: Exception) { -1 }
                if (n < 0) break
                if (n == 0) continue
                synchronized(pcm) { if (pcm.size() < MAX_BYTES) pcm.write(buf, 0, n) }
                var peak = 0
                for (i in 0 until n - 1 step 2) peak = maxOf(peak, Math.abs(((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xff)).toShort().toInt()))
                level = peak / 32768f
            }
        }.also { it.start() }
        return true
    }

    /** Beendet und liefert WAV (oder null, wenn zu kurz < 0,3 s). */
    @Synchronized fun stop(): ByteArray? {
        running = false
        try { rec?.stop() } catch (_: Exception) {}
        try { thread?.join(800) } catch (_: Exception) {}
        try { rec?.release() } catch (_: Exception) {}
        rec = null; thread = null
        val data = synchronized(pcm) { pcm.toByteArray() }
        if (data.size < RATE * 2 * 3 / 10) return null
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + data.size).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(data.size)
        return h.array() + data
    }
}
