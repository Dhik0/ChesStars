package com.brawldraft.assistant.data.sfx

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import com.brawldraft.assistant.data.model.SfxPreset

/**
 * 复盘音效播放器。
 *
 * 内置素材走 `MediaPlayer.create(context, rawRes)`，用户导入的自定义音频走
 * `setDataSource(context, uri)`（Uri 已通过 `takePersistableUriPermission` 持久化授权）。
 * 单实例复用，切换音源前先释放上一个。
 */
class SfxPlayer(private val context: Context) {

    private var player: MediaPlayer? = null

    fun play(preset: SfxPreset, customUri: String?, volume: Float) {
        if (preset == SfxPreset.None) return
        stop()

        val mediaPlayer = createPlayer(preset, customUri) ?: return
        player = mediaPlayer

        runCatching {
            mediaPlayer.setVolume(volume, volume)
            mediaPlayer.setOnCompletionListener { stop() }
            mediaPlayer.start()
        }.onFailure { stop() }
    }

    fun stop() {
        val current = player ?: return
        player = null
        runCatching { if (current.isPlaying) current.stop() }
        runCatching { current.release() }
    }

    fun release() = stop()

    private fun createPlayer(preset: SfxPreset, customUri: String?): MediaPlayer? = runCatching {
        when (preset) {
            SfxPreset.None -> null

            SfxPreset.Custom -> {
                val uri = customUri?.takeIf { it.isNotBlank() }?.let(Uri::parse)
                if (uri == null) {
                    null
                } else {
                    MediaPlayer().apply {
                        setDataSource(context, uri)
                        prepare()
                    }
                }
            }

            else -> preset.rawRes?.let { MediaPlayer.create(context, it) }
        }
    }.getOrNull()
}
