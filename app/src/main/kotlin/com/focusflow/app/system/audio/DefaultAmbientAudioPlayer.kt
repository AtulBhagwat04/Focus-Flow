package com.focusflow.app.system.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import androidx.core.content.ContextCompat
import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.domain.audio.AmbientAudioPlayer
import com.focusflow.core.domain.model.AmbientSound
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

internal interface AudioOutputSink {
    fun play()
    fun pause()
    fun setVolume(volume: Float)
    fun writePcm16(samples: ShortArray, count: Int): Int
    fun stopAndRelease()
}

private class AndroidAudioTrackSink(
    private val sampleRateHz: Int,
) : AudioOutputSink {
    private val minBufBytes = AudioTrack.getMinBufferSize(
        sampleRateHz,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(DEFAULT_BUFFER_FRAMES * BYTES_PER_SAMPLE)

    private val track: AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRateHz)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build(),
        )
        .setBufferSizeInBytes(minBufBytes * 2)
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()

    override fun play() {
        track.play()
    }

    override fun pause() {
        track.pause()
    }

    override fun setVolume(volume: Float) {
        track.setVolume(volume)
    }

    override fun writePcm16(samples: ShortArray, count: Int): Int =
        track.write(samples, 0, count)

    override fun stopAndRelease() {
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING || track.playState == AudioTrack.PLAYSTATE_PAUSED) {
                track.pause()
                track.flush()
                track.stop()
            }
        }
        runCatching { track.release() }
    }
}

/**
 * Pure Kotlin procedural synthesizer producing distinct soothing PCM-16 ambient loops without external binaries.
 */
internal object AmbientSoundSynthesizer {
    fun generateFrame(
        sound: AmbientSound,
        output: ShortArray,
        state: FloatArray, // [0]=lowpass1, [1]=lowpass2, [2]=lfoPhase, [3]=dropEnvelope
        rng: Random,
    ) {
        val twoPi = (2.0 * PI).toFloat()
        for (i in output.indices) {
            val white = rng.nextFloat() * 2f - 1f
            state[2] = (state[2] + LFO_STEP) % twoPi

            val sample = when (sound) {
                AmbientSound.WHITE_NOISE -> {
                    state[0] = state[0] * 0.72f + white * 0.28f
                    state[0] * 0.25f
                }
                AmbientSound.RAIN -> {
                    state[0] = state[0] * 0.86f + white * 0.14f
                    if (rng.nextInt(RAIN_DROP_PROBABILITY_MOD) == 0) {
                        state[3] = 0.25f
                    } else {
                        state[3] *= 0.996f
                    }
                    (state[0] * 0.30f + white * state[3] * 0.18f)
                }
                AmbientSound.FOREST -> {
                    val breezeLfo = 0.55f + 0.45f * sin(state[2])
                    state[0] = state[0] * 0.96f + white * 0.04f
                    state[1] = state[1] * 0.90f + state[0] * 0.10f
                    state[1] * breezeLfo * 0.65f
                }
                AmbientSound.STREAM -> {
                    val rippleLfo = 0.65f + 0.35f * sin(state[2] * 3.1f)
                    state[0] = state[0] * 0.82f + white * 0.18f
                    val band = state[0] - state[1] * 0.55f
                    state[1] = state[1] * 0.92f + state[0] * 0.08f
                    band * rippleLfo * 0.32f
                }
                AmbientSound.COFFEE_SHOP -> {
                    state[0] = state[0] * 0.94f + white * 0.06f
                    val murmurLfo = 0.70f + 0.30f * sin(state[2] * 1.7f)
                    state[0] * murmurLfo * 0.38f
                }
                AmbientSound.NONE -> 0f
            }

            val clamped = (sample * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            output[i] = clamped.toShort()
        }
    }

    private const val LFO_STEP = 0.00022f
    private const val RAIN_DROP_PROBABILITY_MOD = 240
}

private const val SAMPLE_RATE_HZ = 22_050
private const val DEFAULT_BUFFER_FRAMES = 1_024
private const val BYTES_PER_SAMPLE = 2

@Singleton
class DefaultAmbientAudioPlayer internal constructor(
    @ApplicationContext private val context: Context,
    private val dispatcherProvider: DispatcherProvider,
    private val audioFocusRequester: (AudioManager.OnAudioFocusChangeListener) -> Boolean,
    private val audioFocusAbandoner: () -> Unit,
    private val sinkFactory: () -> AudioOutputSink?,
    private val noisyReceiverRegistrar: (BroadcastReceiver, IntentFilter) -> Unit,
    private val noisyReceiverUnregistrar: (BroadcastReceiver) -> Unit,
) : AmbientAudioPlayer {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        dispatcherProvider: DispatcherProvider,
    ) : this(
        context = context,
        dispatcherProvider = dispatcherProvider,
        audioFocusRequester = { false },
        audioFocusAbandoner = {},
        sinkFactory = DEFAULT_SINK_FACTORY,
        noisyReceiverRegistrar = { receiver, filter -> registerNoisyReceiverCompat(context, receiver, filter) },
        noisyReceiverUnregistrar = { receiver -> unregisterNoisyReceiverCompat(context, receiver) },
    ) {
        usePlatformAudioFocus = true
    }

    private var usePlatformAudioFocus = false
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val playerScope = CoroutineScope(SupervisorJob() + dispatcherProvider.default)
    private val stateLock = Any()

    private var sink: AudioOutputSink? = null
    private var playbackJob: Job? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered = false

    private val _currentSound = MutableStateFlow(AmbientSound.NONE)
    override val currentSound: StateFlow<AmbientSound> = _currentSound.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pause()
            }
        }
    }

    internal val afChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> synchronized(stateLock) {
                sink?.setVolume(DUCKED_VOLUME)
            }
            AudioManager.AUDIOFOCUS_GAIN -> synchronized(stateLock) {
                sink?.setVolume(FULL_VOLUME)
                if (!_isPlaying.value && _currentSound.value != AmbientSound.NONE) {
                    startSynthesizerLocked(_currentSound.value)
                }
            }
        }
    }

    override fun play(sound: AmbientSound) {
        if (sound == AmbientSound.NONE) {
            stop()
            return
        }
        synchronized(stateLock) {
            stopSinkAndJobLocked()
            _currentSound.value = sound
            if (!requestAudioFocusInternal()) {
                _isPlaying.value = false
                return
            }
            startSynthesizerLocked(sound)
        }
    }

    override fun pause() {
        synchronized(stateLock) {
            playbackJob?.cancel()
            playbackJob = null
            runCatching { sink?.pause() }
            unregisterNoisyReceiverLocked()
            _isPlaying.value = false
        }
    }

    override fun resume() {
        synchronized(stateLock) {
            val sound = _currentSound.value
            if (sound == AmbientSound.NONE) return
            if (!requestAudioFocusInternal()) {
                _isPlaying.value = false
                return
            }
            startSynthesizerLocked(sound)
        }
    }

    override fun stop() {
        synchronized(stateLock) {
            stopSinkAndJobLocked()
            _isPlaying.value = false
            _currentSound.value = AmbientSound.NONE
            abandonAudioFocusInternal()
        }
    }

    override fun release() {
        stop()
        playerScope.cancel()
    }

    private fun startSynthesizerLocked(sound: AmbientSound) {
        playbackJob?.cancel()
        val activeSink = sink ?: sinkFactory().also { sink = it }
        if (activeSink == null) {
            _isPlaying.value = false
            return
        }
        runCatching {
            activeSink.setVolume(FULL_VOLUME)
            activeSink.play()
        }.onFailure {
            stopSinkAndJobLocked()
            _isPlaying.value = false
            return
        }
        registerNoisyReceiverLocked()
        _isPlaying.value = true

        playbackJob = playerScope.launch {
            val buffer = ShortArray(DEFAULT_BUFFER_FRAMES)
            val dspState = FloatArray(4)
            val rng = Random(sound.ordinal * 7919 + 17)
            while (isActive) {
                AmbientSoundSynthesizer.generateFrame(sound, buffer, dspState, rng)
                val written = runCatching { activeSink.writePcm16(buffer, buffer.size) }.getOrDefault(-1)
                if (written < 0) break
                yield()
            }
        }
    }

    private fun stopSinkAndJobLocked() {
        playbackJob?.cancel()
        playbackJob = null
        unregisterNoisyReceiverLocked()
        sink?.stopAndRelease()
        sink = null
    }

    private fun registerNoisyReceiverLocked() {
        if (!noisyReceiverRegistered) {
            noisyReceiverRegistrar(
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            )
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiverLocked() {
        if (noisyReceiverRegistered) {
            noisyReceiverUnregistrar(noisyReceiver)
            noisyReceiverRegistered = false
        }
    }

    private fun requestAudioFocusInternal(): Boolean {
        if (!usePlatformAudioFocus) return audioFocusRequester(afChangeListener)
        val manager = audioManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val playbackAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(playbackAttributes)
                .setOnAudioFocusChangeListener(afChangeListener)
                .build()
            audioFocusRequest = request
            manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(
                afChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAudioFocusInternal() {
        if (!usePlatformAudioFocus) {
            audioFocusAbandoner()
            return
        }
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { manager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(afChangeListener)
        }
    }

    companion object {
        private const val DUCKED_VOLUME = 0.2f
        private const val FULL_VOLUME = 1.0f

        private val DEFAULT_SINK_FACTORY: () -> AudioOutputSink? = {
            try {
                AndroidAudioTrackSink(SAMPLE_RATE_HZ)
            } catch (_: Exception) {
                null
            }
        }

        private fun registerNoisyReceiverCompat(
            context: Context,
            receiver: BroadcastReceiver,
            filter: IntentFilter,
        ) {
            try {
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED,
                )
            } catch (_: Exception) {
                // Non-fatal in restricted/test hosts
            }
        }

        private fun unregisterNoisyReceiverCompat(
            context: Context,
            receiver: BroadcastReceiver,
        ) {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
                // Already unregistered
            }
        }
    }
}
