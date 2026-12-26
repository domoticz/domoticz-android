package nl.hnogames.domoticz.sensors.source

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/** The sound. None of this needs a permission the app does not have. */
class AndroidAudioSource(context: Context) : AudioSource {
    private val context = context.applicationContext

    private val manager get() = context.getSystemService(AudioManager::class.java)

    override fun mode(): Int? = manager?.mode

    override fun outputs(): List<Int>? = manager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.map { it.type }

    override fun microphoneMuted(): Boolean? = manager?.isMicrophoneMute

    override fun musicPlaying(): Boolean? = manager?.isMusicActive

    override fun speakerphone(): Boolean? {
        val audio = manager ?: return null
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT < 31) return audio.isSpeakerphoneOn
        return audio.communicationDevice?.let { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
    }

    override fun volume(stream: VolumeStream): VolumeRaw? {
        val audio = manager ?: return null
        val type = when (stream) {
            VolumeStream.ALARM -> AudioManager.STREAM_ALARM
            VolumeStream.CALL -> AudioManager.STREAM_VOICE_CALL
            VolumeStream.MUSIC -> AudioManager.STREAM_MUSIC
            VolumeStream.RING -> AudioManager.STREAM_RING
            VolumeStream.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
            VolumeStream.SYSTEM -> AudioManager.STREAM_SYSTEM
            VolumeStream.ACCESSIBILITY -> AudioManager.STREAM_ACCESSIBILITY
            VolumeStream.DIAL_TONE -> AudioManager.STREAM_DTMF
            VolumeStream.ASSISTANT ->
                if (Build.VERSION.SDK_INT >= 37) AudioManager.STREAM_ASSISTANT else return null
        }
        return VolumeRaw(audio.getStreamVolume(type), audio.getStreamMaxVolume(type))
    }
}
