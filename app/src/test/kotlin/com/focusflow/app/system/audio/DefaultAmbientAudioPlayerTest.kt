package com.focusflow.app.system.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.domain.model.AmbientSound
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class DefaultAmbientAudioPlayerTest {

    private class FakeSink : AudioOutputSink {
        val firstFrameWritten = CountDownLatch(1)
        @Volatile var playCalls = 0
        @Volatile var pauseCalls = 0
        @Volatile var releaseCalls = 0
        @Volatile var lastVolume = 1.0f
        @Volatile var samplesWritten = 0

        override fun play() {
            playCalls++
        }

        override fun pause() {
            pauseCalls++
        }

        override fun setVolume(volume: Float) {
            lastVolume = volume
        }

        override fun writePcm16(samples: ShortArray, count: Int): Int {
            samplesWritten += count
            firstFrameWritten.countDown()
            return count
        }

        override fun stopAndRelease() {
            releaseCalls++
        }
    }

    private val backgroundDispatchers = object : DispatcherProvider {
        override val main: CoroutineDispatcher = Dispatchers.Default
        override val io: CoroutineDispatcher = Dispatchers.IO
        override val default: CoroutineDispatcher = Dispatchers.Default
        override val unconfined: CoroutineDispatcher = Dispatchers.Unconfined
    }

    @Test
    fun playPauseStopAndNoisyBroadcast_manageAudioLifecycleWithoutLeaks() {
        val context = mockk<Context>(relaxed = true)
        val fakeSink = FakeSink()
        var registeredReceiver: BroadcastReceiver? = null
        var unregisterCount = 0
        var abandonedFocus = false

        val player = DefaultAmbientAudioPlayer(
            context = context,
            dispatcherProvider = backgroundDispatchers,
            audioFocusRequester = { true },
            audioFocusAbandoner = { abandonedFocus = true },
            sinkFactory = { fakeSink },
            noisyReceiverRegistrar = { receiver, _ -> registeredReceiver = receiver },
            noisyReceiverUnregistrar = {
                unregisterCount++
                registeredReceiver = null
            },
        )

        player.play(AmbientSound.RAIN)
        assertTrue(fakeSink.firstFrameWritten.await(2, TimeUnit.SECONDS))
        assertEquals(AmbientSound.RAIN, player.currentSound.value)
        assertTrue(player.isPlaying.value)
        assertEquals(1, fakeSink.playCalls)
        assertTrue(fakeSink.samplesWritten > 0)
        assertTrue(registeredReceiver != null)

        // Headphone unplugged -> ACTION_AUDIO_BECOMING_NOISY pauses cleanly and unregisters receiver
        val noisyIntent = mockk<Intent> {
            every { action } returns AudioManager.ACTION_AUDIO_BECOMING_NOISY
        }
        registeredReceiver?.onReceive(context, noisyIntent)
        assertFalse(player.isPlaying.value)
        assertEquals(1, unregisterCount)

        // Resume then lose audio focus -> ducks then pauses
        player.resume()
        assertTrue(player.isPlaying.value)
        player.afChangeListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertEquals(0.2f, fakeSink.lastVolume, 0.01f)
        player.afChangeListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(player.isPlaying.value)

        // Selecting NONE stops playback and abandons audio focus
        player.play(AmbientSound.NONE)
        assertEquals(AmbientSound.NONE, player.currentSound.value)
        assertTrue(abandonedFocus)
        assertTrue(fakeSink.releaseCalls >= 1)

        player.release()
    }

    @Test
    fun synthesizer_generatesNonSilentBoundedSamplesForEverySoundscape() {
        val buffer = ShortArray(256)
        for (sound in AmbientSound.entries) {
            if (sound == AmbientSound.NONE) continue
            val state = FloatArray(4)
            AmbientSoundSynthesizer.generateFrame(sound, buffer, state, Random(42))
            assertTrue("Sound $sound should produce audible waveform", buffer.any { it != 0.toShort() })
        }
    }
}
