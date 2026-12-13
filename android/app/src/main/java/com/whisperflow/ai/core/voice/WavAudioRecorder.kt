package com.whisperflow.ai.core.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import com.whisperflow.ai.core.diagnostics.AppLogger
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.sqrt

sealed interface RecordingResult {
    data class Recorded(val file: File, val durationMs: Long) : RecordingResult
    data class TooShort(val durationMs: Long) : RecordingResult
    data class Failed(val message: String) : RecordingResult
}

/**
 * Records 16 kHz mono 16-bit PCM WAV files directly into [Context.getCacheDir],
 * computing live audio RMS levels and discarding clips shorter than 0.5 seconds.
 */
class WavAudioRecorder(private val context: Context) {

    @Volatile private var recording = false
    @Volatile private var startedAtMs = 0L
    @Volatile private var pcmBytesWritten = 0L
    private var audioRecord: AudioRecord? = null
    private var workerThread: Thread? = null
    private var currentFile: File? = null

    @SuppressLint("MissingPermission")
    fun start(onLevel: (Float) -> Unit = {}, onError: (String) -> Unit = {}): Boolean {
        if (recording) return true
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            onError("Microphone hardware format unavailable")
            return false
        }

        val bufferSize = (minBuf * 2).coerceAtLeast(SAMPLE_RATE_HZ / 2)
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        } catch (e: Exception) {
            AppLogger.w(TAG, "AudioRecord creation failed", e)
            onError("Could not access microphone")
            return false
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            onError("Microphone initialization failed")
            return false
        }

        val file = File(context.cacheDir, "flow_stt_${System.currentTimeMillis()}.wav")
        currentFile = file
        pcmBytesWritten = 0L
        startedAtMs = SystemClock.elapsedRealtime()
        recording = true
        audioRecord = record

        try {
            RandomAccessFile(file, "rw").use { raf ->
                raf.write(buildWavHeader(pcmDataBytes = 0))
            }
            record.startRecording()
        } catch (e: Exception) {
            AppLogger.e(TAG, "AudioRecord.startRecording failed", e)
            recording = false
            runCatching { record.release() }
            audioRecord = null
            runCatching { file.delete() }
            currentFile = null
            onError("Microphone capture blocked by Android")
            return false
        }

        workerThread = thread(start = true, name = "FlowWavRecorder") {
            val buf = ByteArray(bufferSize.coerceAtLeast(2048))
            try {
                RandomAccessFile(file, "rw").use { raf ->
                    raf.seek(WAV_HEADER_BYTES.toLong())
                    while (recording) {
                        val read = record.read(buf, 0, buf.size)
                        if (read > 0) {
                            raf.write(buf, 0, read)
                            pcmBytesWritten += read
                            onLevel(computeNormalizedRms(buf, read))
                        }
                    }
                    // Patch RIFF & data chunk sizes before closing
                    raf.seek(0L)
                    raf.write(buildWavHeader(pcmBytesWritten.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
                }
            } catch (e: Exception) {
                AppLogger.e(TAG, "WAV write error", e)
            }
        }
        return true
    }

    fun stop(): RecordingResult {
        val file = currentFile
        val elapsedMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
        recording = false
        runCatching { audioRecord?.stop() }
        runCatching { workerThread?.join(600L) }
        runCatching { audioRecord?.release() }
        audioRecord = null
        workerThread = null
        currentFile = null

        if (file == null || !file.exists()) {
            return RecordingResult.Failed("No audio recorded")
        }

        if (!isClipLongEnough(elapsedMs, pcmBytesWritten)) {
            runCatching { file.delete() }
            return RecordingResult.TooShort(elapsedMs)
        }
        return RecordingResult.Recorded(file, elapsedMs)
    }

    fun cancel() {
        val file = currentFile
        recording = false
        runCatching { audioRecord?.stop() }
        runCatching { workerThread?.join(400L) }
        runCatching { audioRecord?.release() }
        audioRecord = null
        workerThread = null
        currentFile = null
        runCatching { file?.delete() }
    }

    companion object {
        private const val TAG = "WavAudioRecorder"
        const val SAMPLE_RATE_HZ = 16_000
        const val CHANNELS = 1
        const val BITS_PER_SAMPLE = 16
        const val WAV_HEADER_BYTES = 44
        const val MIN_CLIP_DURATION_MS = 500L
        const val MIN_PCM_BYTES = (SAMPLE_RATE_HZ * CHANNELS * (BITS_PER_SAMPLE / 8) * MIN_CLIP_DURATION_MS) / 1000L

        fun isClipLongEnough(durationMs: Long, pcmBytes: Long): Boolean =
            durationMs >= MIN_CLIP_DURATION_MS && pcmBytes >= MIN_PCM_BYTES / 2

        fun buildWavHeader(
            pcmDataBytes: Int,
            sampleRate: Int = SAMPLE_RATE_HZ,
            channels: Int = CHANNELS,
            bitsPerSample: Int = BITS_PER_SAMPLE,
        ): ByteArray {
            val byteRate = sampleRate * channels * (bitsPerSample / 8)
            val blockAlign = channels * (bitsPerSample / 8)
            val totalDataLen = pcmDataBytes + 36
            val buf = ByteBuffer.allocate(WAV_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            buf.put("RIFF".toByteArray(Charsets.US_ASCII))
            buf.putInt(totalDataLen)
            buf.put("WAVE".toByteArray(Charsets.US_ASCII))
            buf.put("fmt ".toByteArray(Charsets.US_ASCII))
            buf.putInt(16) // PCM subchunk size
            buf.putShort(1.toShort()) // AudioFormat = PCM (1)
            buf.putShort(channels.toShort())
            buf.putInt(sampleRate)
            buf.putInt(byteRate)
            buf.putShort(blockAlign.toShort())
            buf.putShort(bitsPerSample.toShort())
            buf.put("data".toByteArray(Charsets.US_ASCII))
            buf.putInt(pcmDataBytes)
            return buf.array()
        }

        fun computeNormalizedRms(pcm16Le: ByteArray, length: Int): Float {
            val samples = length / 2
            if (samples <= 0) return 0f
            var sumSq = 0.0
            var i = 0
            while (i + 1 < length) {
                val lo = pcm16Le[i].toInt() and 0xFF
                val hi = pcm16Le[i + 1].toInt()
                val sample = (hi shl 8) or lo
                sumSq += sample.toDouble() * sample.toDouble()
                i += 2
            }
            val rms = sqrt(sumSq / samples) / 32768.0
            return (rms * 5.0).toFloat().coerceIn(0f, 1f)
        }
    }
}
