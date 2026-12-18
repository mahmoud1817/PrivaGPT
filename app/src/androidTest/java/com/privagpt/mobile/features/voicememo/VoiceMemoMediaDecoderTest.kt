package com.privagpt.mobile.features.voicememo

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.privagpt.mobile.features.livesub.SubtitleFileEngine
import com.privagpt.mobile.features.livesub.WavAudioUtil
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceMemoMediaDecoderTest {
    @Test fun mp3() = checkDecode("recorder.mp3")
    @Test fun m4aAac() = checkDecode("recorder.m4a")
    @Test fun rawAac() = checkDecode("recorder.aac")
    @Test fun oggOpus() = checkDecode("voice-opus.ogg")
    @Test fun oggVorbis() = checkDecode("voice-vorbis.ogg")
    @Test fun wav16() = checkDecode("recorder.wav")
    @Test fun wav8() = checkDecode("recorder-8bit.wav")
    @Test fun flac() = checkDecode("recorder.flac")
    @Test fun amr() = checkDecode("recorder.amr")
    @Test fun recorder3gp() = checkDecode("recorder.3gp")
    @Test fun mismatchedSuffixUsesRealTrack() = checkDecode("recorder.m4a", ".mp3")

    private fun checkDecode(name: String, suffix: String = ".${name.substringAfterLast('.')}") = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val file = File.createTempFile("voice-memo-fixture-", suffix, inst.targetContext.cacheDir)
        try {
            inst.context.assets.open("voice-memo-formats/$name").use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            var count = 0
            var last = 0L
            var maxLevel = 0.0
            // This calls the production decoder; transcribing a tone is neither necessary nor useful.
            val duration = SubtitleFileEngine.decode(inst.targetContext, Uri.fromFile(file), 20) { start, end, samples ->
                assertTrue("$name: sequence", start >= last && end > start)
                last = end
                count += samples.size
                maxLevel = maxOf(maxLevel, WavAudioUtil.computeRms(samples, samples.size))
            }
            assertTrue("$name: duration was $duration us", duration in 900_000L..1_700_000L)
            assertTrue("$name: sample count was $count", count in 14_000..27_200)
            assertTrue("$name: audio was not silent", maxLevel > 0.02)
        } finally {
            file.delete()
        }
    }
}
