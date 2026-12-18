package com.cheffoodie.app.data

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * 全部音效由代码合成（正弦波 + 指数衰减包络），不依赖任何音频文件。
 *
 * 厨房事件音：
 *  - CHIME   下单成功：A5 → D6，温柔双音
 *  - ACCEPT  接单：C6-E6-G6 上行琶音
 *  - REJECT  拒单：A4 → E4 下行两音
 *  - TAP     轻点
 *
 * 小游戏场景音（四款共用一套，按语义分色）：
 *  - START   开局：清脆上行两音
 *  - HIT     拍中 / 接到 / 配对成功：短促甜音
 *  - MISS    拍错 / 漏单 / 断连击：闷闷下行
 *  - ITEM    拾到普通道具：叮咚双音
 *  - STAR    五角星 → 暴走启动：急促上行琶音 + 高亮尾音
 *  - POTATO  黄焖土豆（特殊菜品）：更亮的四音阶
 *  - MERGE   合成成功：随层数上扬的双音
 *  - CLEAR   过关：欢快三连音
 *  - OVER    收摊 / 失败：下行收尾
 *  - FLIP    翻牌：轻柔点音
 */
object Sound {

    enum class Cue {
        CHIME, ACCEPT, REJECT, TAP,
        START, HIT, MISS, ITEM, STAR, POTATO, MERGE, CLEAR, OVER, FLIP,
        TAUNT, PUNISH, RAGE
    }

    private const val RATE = 44100
    private val cache = HashMap<Cue, ShortArray>()

    private fun tone(freq: Double, ms: Int, amp: Double, decay: Double = 5.0): ShortArray {
        val n = RATE * ms / 1000
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / RATE
            val env = exp(-decay * t) * (1 - exp(-600.0 * t))  // 快速起音 + 指数衰减
            val s = sin(2 * PI * freq * t) * 0.75 + sin(4 * PI * freq * t) * 0.18
            out[i] = (s * env * amp * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun join(vararg parts: ShortArray): ShortArray {
        val total = parts.sumOf { it.size }
        val out = ShortArray(total)
        var p = 0
        parts.forEach { a -> a.copyInto(out, p); p += a.size }
        return out
    }

    private fun render(cue: Cue): ShortArray = when (cue) {
        Cue.CHIME -> join(tone(880.0, 150, 0.55, 6.0), tone(1174.7, 460, 0.5, 3.6))
        Cue.ACCEPT -> join(
            tone(1046.5, 90, 0.42, 7.0),
            tone(1318.5, 90, 0.45, 7.0),
            tone(1568.0, 380, 0.5, 3.2)
        )
        Cue.REJECT -> join(tone(440.0, 170, 0.45, 5.0), tone(329.6, 420, 0.42, 3.4))
        Cue.TAP -> tone(1400.0, 45, 0.3, 14.0)
        // —— 小游戏场景音 ——
        Cue.START -> join(
            tone(659.3, 90, 0.42, 7.0),
            tone(987.8, 240, 0.5, 4.2)
        )
        Cue.HIT -> join(tone(1046.5, 55, 0.36, 12.0), tone(1318.5, 90, 0.3, 7.0))
        Cue.MISS -> join(tone(300.0, 130, 0.34, 8.0), tone(220.0, 200, 0.3, 5.0))
        Cue.ITEM -> join(tone(784.0, 80, 0.4, 9.0), tone(1174.7, 180, 0.42, 5.0))
        // 暴走启动：连续四音冲刺 + 一颗高音爆点
        Cue.STAR -> join(
            tone(523.3, 70, 0.4, 8.0), tone(659.3, 70, 0.42, 8.0),
            tone(784.0, 70, 0.44, 8.0), tone(1046.5, 90, 0.46, 7.0),
            tone(1568.0, 420, 0.5, 3.0)
        )
        // 黄焖土豆：更俏皮的上行四音
        Cue.POTATO -> join(
            tone(587.3, 80, 0.4, 8.0), tone(698.5, 80, 0.42, 8.0),
            tone(880.0, 80, 0.44, 8.0), tone(1174.7, 300, 0.48, 4.0)
        )
        Cue.MERGE -> join(tone(880.0, 80, 0.36, 9.0), tone(1318.5, 200, 0.4, 5.0))
        Cue.CLEAR -> join(
            tone(659.3, 100, 0.4, 7.0),
            tone(830.6, 100, 0.42, 7.0),
            tone(1046.5, 320, 0.48, 4.0)
        )
        Cue.OVER -> join(tone(523.3, 140, 0.36, 6.0), tone(349.2, 180, 0.34, 5.0), tone(261.6, 380, 0.34, 3.4))
        Cue.FLIP -> tone(932.3, 45, 0.26, 13.0)
        // 拍蒜假动作嘲讽：三连下滑的「略略略～」
        Cue.TAUNT -> join(
            tone(880.0, 75, 0.36, 9.0), tone(739.9, 75, 0.34, 9.0),
            tone(587.3, 80, 0.34, 9.0), tone(440.0, 190, 0.38, 5.0)
        )
        // 吃到辣椒的惩罚：低沉闷响，一听就是「糟了」
        Cue.PUNISH -> join(
            tone(196.0, 110, 0.34, 8.0), tone(123.5, 220, 0.58, 3.2),
            tone(82.4, 320, 0.55, 2.4), tone(61.7, 360, 0.45, 2.0)
        )
        // 暴走循环 BGM：约 1.6 秒一轮的激昂小冲刺，AudioTrack 循环播放
        Cue.RAGE -> join(
            tone(523.3, 95, 0.34, 8.0), tone(659.3, 95, 0.34, 8.0),
            tone(784.0, 95, 0.36, 8.0), tone(659.3, 90, 0.32, 9.0),
            tone(880.0, 95, 0.36, 8.0), tone(1046.5, 110, 0.38, 7.0),
            tone(880.0, 90, 0.34, 9.0), tone(987.8, 95, 0.36, 8.0),
            tone(1174.7, 110, 0.38, 7.0), tone(880.0, 90, 0.32, 9.0),
            tone(784.0, 95, 0.34, 8.0), tone(659.3, 95, 0.34, 8.0),
            tone(784.0, 95, 0.36, 8.0), tone(1046.5, 185, 0.4, 5.0)
        )
    }

    fun play(cue: Cue, force: Boolean = true) {
        if (!force) return
        runCatching {
            val pcm = cache.getOrPut(cue) { render(cue) }
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            track.write(pcm, 0, pcm.size)
            track.setVolume(0.9f)
            track.play()
            android.util.Log.d(
                "ChefSound",
                "play $cue ok state=${track.playState} samples=${pcm.size}"
            )
            // 播放完自动释放
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                runCatching { track.stop(); track.release() }
            }, (pcm.size * 1000L / RATE) + 300)
        }.onFailure { android.util.Log.w("ChefSound", "play $cue failed: ${it.message}") }
    }

    private var loopTrack: AudioTrack? = null

    /** 循环播放一段背景 BGM（暴走模式用），再次调用会先停掉上一段。 */
    @Synchronized
    fun startLoop(cue: Cue, force: Boolean = true, volume: Float = 0.5f) {
        if (!force) return
        stopLoop()
        runCatching {
            val pcm = cache.getOrPut(cue) { render(cue) }
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            track.write(pcm, 0, pcm.size)
            track.setLoopPoints(0, pcm.size, -1)
            track.setVolume(volume)
            track.play()
            loopTrack = track
        }.onFailure { android.util.Log.w("ChefSound", "loop $cue failed: ${it.message}") }
    }

    @Synchronized
    fun stopLoop() {
        runCatching {
            loopTrack?.let { runCatching { it.stop() }; it.release() }
        }
        loopTrack = null
    }
}
