package com.skydivephone.app.live

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Bidirectional raw PCM audio engine matching Google Gemini Live API:
 * - Mic capture: 16 kHz, 16-bit little-endian mono PCM (20-40ms chunks)
 * - Speaker playback: 24 kHz, 16-bit little-endian mono PCM with instant barge-in flush
 */
class LiveAudioEngine(
    private val scope: CoroutineScope,
    private val onMicChunk: (ByteArray) -> Unit,
    private val onAmplitude: (Float) -> Unit
) {
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var captureJob: Job? = null

    @Volatile
    private var isMuted = true

    @Volatile
    private var isSpeaking = false

    fun setMuted(muted: Boolean) {
        isMuted = muted
        if (muted) onAmplitude(0f)
    }

    @SuppressLint("MissingPermission")
    fun startCapture() {
        if (captureJob?.isActive == true) return
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        // 40 ms chunks = 640 samples * 2 bytes = 1280 bytes
        val chunkBytes = 1280
        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrNull() ?: return

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return
        }

        audioRecord = recorder
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true }
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true }
        }

        recorder.startRecording()
        captureJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(chunkBytes)
            while (isActive) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0 && !isMuted) {
                    val rms = computeRms(buffer, read)
                    onAmplitude(rms)
                    onMicChunk(buffer.copyOf(read))
                } else if (isMuted && !isSpeaking) {
                    onAmplitude(0f)
                }
            }
        }
    }

    fun stopCapture() {
        captureJob?.cancel()
        captureJob = null
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        runCatching { echoCanceler?.release() }
        runCatching { noiseSuppressor?.release() }
        echoCanceler = null
        noiseSuppressor = null
        onAmplitude(0f)
    }

    private fun ensureTrack(): AudioTrack {
        val existing = audioTrack
        if (existing != null && existing.state == AudioTrack.STATE_INITIALIZED) return existing

        val sampleRate = 24000
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)

        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also {
                it.play()
                audioTrack = it
            }
    }

    fun playPcm24k(pcmBytes: ByteArray) {
        if (pcmBytes.isEmpty()) return
        isSpeaking = true
        onAmplitude(computeRms(pcmBytes, pcmBytes.size))
        runCatching {
            val track = ensureTrack()
            track.write(pcmBytes, 0, pcmBytes.size, AudioTrack.WRITE_NON_BLOCKING)
        }
    }

    fun interruptPlayback() {
        isSpeaking = false
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.play()
        }
    }

    fun markTurnDone() {
        isSpeaking = false
    }

    fun release() {
        stopCapture()
        runCatching {
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null
    }

    private fun computeRms(bytes: ByteArray, length: Int): Float {
        var sum = 0.0
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort() / 32768.0
            sum += sample * sample
            count++
            i += 2
        }
        if (count == 0) return 0f
        return (sqrt(sum / count) * 4.0).toFloat().coerceIn(0f, 1f)
    }
}
