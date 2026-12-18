package com.privagpt.mobile.features.calltranslate

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.privagpt.mobile.features.livesub.PcmAccumulator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Only records one user-initiated voice turn, while the interpreter UI is visible. */
internal class InterpreterTurnRecorder {
    private val lock = Any()
    private var record: AudioRecord? = null
    private var stopped = false

    fun stop() = synchronized(lock) {
        stopped = true
        runCatching { record?.stop() }
        Unit
    }

    @SuppressLint("MissingPermission")
    suspend fun capture(): ShortArray = withContext(Dispatchers.IO) {
        val rate = 16_000
        val maxSamples = rate * 20
        val frame = ShortArray(800)
        val output = PcmAccumulator(rate)
        val recorder = synchronized(lock) {
            if (stopped) return@withContext ShortArray(0)
            val minBuffer = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            check(minBuffer > 0) { "الميكروفون غير متاح." }
            val created = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer * 2, 3_200))
            try {
                check(created.state == AudioRecord.STATE_INITIALIZED) { "الميكروفون غير متاح." }
                created.startRecording()
                check(created.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "الميكروفون مشغول." }
                record = created
                created
            } catch (t: Exception) {
                created.release()
                throw t
            }
        }
        try {
            var emptyReads = 0
            while (output.size < maxSamples && synchronized(lock) { !stopped }) {
                currentCoroutineContext().ensureActive()
                val count = recorder.read(frame, 0, minOf(frame.size, maxSamples - output.size))
                if (count <= 0) {
                    if (synchronized(lock) { stopped }) break
                    check(count >= 0 && ++emptyReads < 20) { "توقف الميكروفون أثناء التسجيل." }
                } else {
                    emptyReads = 0
                    output.append(frame, count)
                }
            }
            output.drain()
        } finally {
            synchronized(lock) {
                record = null
                runCatching { recorder.stop() }
                recorder.release()
            }
        }
    }
}
