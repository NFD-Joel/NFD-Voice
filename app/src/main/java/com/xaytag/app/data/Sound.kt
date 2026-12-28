package com.xaytag.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.media.*
import android.net.Uri
import com.xaytag.app.core.Pauses
import com.xaytag.app.core.RATE
import java.io.IOException
import java.nio.ByteOrder

/** Woher der Ton kommt. In den Tests eine Datei statt des Mikrofons. */
interface Source : AutoCloseable { /** Füllt [into], -1 am Ende. */ fun read(into: FloatArray): Int }

@SuppressLint("MissingPermission")
class Microphone : Source {
    private val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE)
    private val record = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size * 2)
    private val buf = ShortArray(1600)
    init { if (record.state != AudioRecord.STATE_INITIALIZED) { record.release(); throw IOException("The microphone is not available") }; record.startRecording(); if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) { record.release(); throw IOException("Another app is using the microphone") } }
    override fun read(into: FloatArray): Int { val n = record.read(buf, 0, minOf(buf.size, into.size)); if (n < 0) return -1; for (i in 0 until n) into[i] = buf[i] / 32768f; return n }
    override fun close() { runCatching { record.stop() }; record.release() }
}

/** Liest eine Tondatei als 16 kHz mono. [each] bekommt Stücke und den Anteil und liefert false zum Abbrechen. */
fun decode(context: Context, uri: Uri, each: (FloatArray, Float) -> Boolean) {
    val source = MediaExtractor()
    try {
        source.setDataSource(context, uri, null)
        val track = (0 until source.trackCount).firstOrNull { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: throw IOException("There is no sound in this file")
        source.selectTrack(track); val format = source.getTrackFormat(track)
        val length = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        try {
            codec.configure(format, null, null, 0); codec.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE); var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT); var float = false
            val info = MediaCodec.BufferInfo(); var fed = false
            // Umrechnen auf 16 kHz: Mittelwert über das, was in einen neuen Wert fällt
            var phase = 0.0; var sum = 0f; var count = 0; var last = 0f
            while (true) {
                if (!fed) { val i = codec.dequeueInputBuffer(5000); if (i >= 0) { val n = source.readSampleData(codec.getInputBuffer(i)!!, 0); if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { codec.queueInputBuffer(i, 0, n, source.sampleTime, 0); source.advance() } } }
                val o = codec.dequeueOutputBuffer(info, 5000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { val f = codec.outputFormat; rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT); float = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT }
                if (o < 0) continue
                val b = codec.getOutputBuffer(o)!!.order(ByteOrder.LITTLE_ENDIAN); b.position(info.offset); b.limit(info.offset + info.size)
                val s = b.asShortBuffer(); val fl = b.asFloatBuffer(); val frames = (if (float) fl.remaining() else s.remaining()) / channels
                val out = FloatArray((frames.toLong() * RATE / rate + 2).toInt() + 1); var n = 0; val add = RATE.toDouble() / rate
                for (i in 0 until frames) {
                    var v = 0f; for (c in 0 until channels) v += if (float) fl.get() else s.get() / 32768f
                    v /= channels; sum += v; count++; phase += add
                    while (phase >= 1) { phase -= 1; if (count > 0) { last = sum / count; sum = 0f; count = 0 }; if (n < out.size) out[n++] = last }
                }
                codec.releaseOutputBuffer(o, false)
                if (n > 0 && !each(out.copyOf(n), if (length > 0) (info.presentationTimeUs.toFloat() / length).coerceIn(0f, 1f) else 0f)) return
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        } finally { runCatching { codec.stop() }; codec.release() }
    } finally { source.release() }
}

/** Eine Tondatei, die gelesen wird, so schnell es geht. */
class SoundFile(context: Context, uri: Uri) : Source {
    private val queue = java.util.concurrent.ArrayBlockingQueue<FloatArray>(24)
    @Volatile var progress = 0f; private set
    @Volatile private var closed = false
    @Volatile private var error: Throwable? = null
    private var rest = FloatArray(0)
    private val thread = kotlin.concurrent.thread(name = "decode") {
        try { decode(context, uri) { b, p -> progress = p; put(b) } } catch (e: Throwable) { error = e }
        put(END)
    }
    private fun put(b: FloatArray): Boolean { while (!closed) if (queue.offer(b, 100, java.util.concurrent.TimeUnit.MILLISECONDS)) return true; return false }
    override fun read(into: FloatArray): Int {
        if (rest.isEmpty()) { val b = queue.poll(200, java.util.concurrent.TimeUnit.MILLISECONDS) ?: return 0; if (b === END) { queue.offer(END); error?.let { android.util.Log.w("NFD", it); throw IOException("There is no readable sound in this file") }; return -1 }; rest = b }
        val n = minOf(rest.size, into.size); rest.copyInto(into, 0, 0, n); rest = rest.copyOfRange(n, rest.size); return n
    }
    override fun close() { closed = true }
    private companion object { val END = FloatArray(0) }
}
