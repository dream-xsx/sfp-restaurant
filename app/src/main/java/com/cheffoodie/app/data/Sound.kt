package com.cheffoodie.app.data

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * 全部音效由代码合成（正弦波/噪声 + 指数衰减包络），不依赖任何音频文件。
 *
 * 小游戏统一用一套「厨房拟声库」（短促、软、带点傻气，避免尖锐电子提示音）：
 *  - WOOD    点击/翻牌/移动：木勺轻碰锅沿「哆」80–120ms
 *  - POP     得分/合成成功：食材「啵」地合在一起
 *  - GARLIC  拍中蒜头：木杵捣蒜闷响 + 一声短「嗷」（不同蒜头音高不同，见 playGarlic）
 *  - CHILI   拍中辣椒：「嘶——哈！」辣到抽气
 *  - CHOP    连击每 5 连：越来越快的切菜「哒哒哒」（见 playChop）
 *  - COVER   失败/超时：锅盖掉地上 + 客人叹气（软闷音，带喜感）
 *  - NEXT    下一把/再来：一声「嗝」的气声
 *  - IGNITE  开局「开火」：呼一下点着 + 油锅滋啦
 *  - TICK    时间快到的时钟滴答
 *  - GOLD    蒜你狠金蒜：叮叮当当的金币脆响
 * 原有厨房/订单音效（CHIME/ACCEPT/REJECT/TAP/START/HIT/MISS/ITEM/STAR/POTATO/MERGE/CLEAR/OVER/FLIP/TAUNT/PUNISH/RAGE）保持兼容。
 */
object Sound {

    enum class Cue {
        CHIME, ACCEPT, REJECT, TAP,
        START, HIT, MISS, ITEM, STAR, POTATO, MERGE, CLEAR, OVER, FLIP,
        TAUNT, PUNISH, RAGE,
        // 厨房拟声库（V2.0）
        WOOD, POP, GARLIC, CHILI, CHOP, COVER, NEXT, IGNITE, TICK, GOLD
    }

    /** 音效场景：各小游戏用同一套拟声库，但按场景变调/滤波/加回声，各有音色特色。 */
    enum class Scene { HOME, MERGE, MOLE, MEMORY, CATCH }

    private var scene: Scene = Scene.HOME

    /** 每个场景的音色：pitch 变调（<1 更闷更沉，>1 更脆更亮）、lp 一阶低通（1=不滤）、gain 增益、echo 短回声 */
    private class Style(val pitch: Float, val lp: Float, val gain: Float, val echo: Float)

    private fun styleFor(s: Scene): Style? = when (s) {
        Scene.HOME -> null
        // 合成大龙虾：暖而圆润的「啵」，略沉一点，像砂锅里的咕嘟
        Scene.MERGE -> Style(0.93f, 0.34f, 0.95f, 0f)
        // 拍蒜：木杵闷响，更低更厚，带点木头共鸣
        Scene.MOLE -> Style(0.82f, 0.46f, 1.02f, 0f)
        // 记菜单：干净清亮的小铃铛/翻纸声
        Scene.MEMORY -> Style(1.16f, 1f, 0.88f, 0.14f)
        // 哐哐吃：脆生生、带一点弹性的气泡回声
        Scene.CATCH -> Style(1.30f, 1f, 0.92f, 0.30f)
    }

    @Synchronized
    fun setScene(s: Scene) {
        if (scene != s) {
            scene = s
            shapedCache.clear()
        }
    }

    private val shapedCache = HashMap<Cue, ShortArray>()

    @Synchronized
    private fun shaped(cue: Cue): ShortArray = shapedCache.getOrPut(cue) {
        val pcm = cache.getOrPut(cue) { render(cue) }
        val st = styleFor(scene)
        if (st == null) pcm else shape(pcm, st)
    }

    private fun shape(pcm: ShortArray, st: Style): ShortArray {
        // 变调：线性插值重采样（音高变化会连带改变时长，对短音效正好像「更脆/更慢」）
        val n = (pcm.size / st.pitch).toInt().coerceAtLeast(1)
        val pitched = FloatArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val pos = i * st.pitch
            val i0 = pos.toInt().coerceAtMost(pcm.size - 1)
            val i1 = (i0 + 1).coerceAtMost(pcm.size - 1)
            val f = pos - i0
            val raw = pcm[i0] * (1f - f) + pcm[i1] * f
            lp += (raw - lp) * st.lp
            pitched[i] = lp * st.gain
        }
        if (st.echo <= 0f) {
            return ShortArray(n) { pitched[it].toInt().coerceIn(-32767, 32767).toShort() }
        }
        val delay = (RATE * 0.072f).toInt()
        val out = ShortArray(n + delay)
        for (i in 0 until n + delay) {
            var v = if (i < n) pitched[i] else 0f
            if (i >= delay && i - delay < n) v += pitched[i - delay] * st.echo
            out[i] = v.toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private const val RATE = 44100
    private val cache = HashMap<Cue, ShortArray>()
    private val garlicCache = HashMap<Int, ShortArray>()
    private val chopCache = HashMap<Int, ShortArray>()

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

    /** 频率滑音：用来做「啵」「嗝」这种软软的厨房拟声 */
    private fun sweep(f1: Double, f2: Double, ms: Int, amp: Double, decay: Double = 6.0): ShortArray {
        val n = RATE * ms / 1000
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / RATE
            val k = i.toDouble() / n.coerceAtLeast(1)
            val f = f1 + (f2 - f1) * k
            phase += 2 * PI * f / RATE
            val env = exp(-decay * t) * (1 - exp(-700.0 * t)) * (1 - k * 0.25)
            out[i] = (sin(phase) * env * amp * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    /**
     * 噪声：气声、嘶声、锅盖、油锅底噪都靠它。
     * lp 0=最亮，越接近 1 越闷（一阶低通）。
     */
    private fun noise(
        ms: Int,
        amp: Double,
        decay: Double = 8.0,
        attack: Double = 600.0,
        seed: Int = 7,
        lp: Double = 0.0
    ): ShortArray {
        val n = RATE * ms / 1000
        val out = ShortArray(n)
        val rnd = Random(seed)
        var prev = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / RATE
            val raw = rnd.nextDouble() * 2 - 1
            prev += (raw - prev) * (1.0 - lp)
            val env = exp(-decay * t) * (1 - exp(-attack * t))
            out[i] = (prev * env * amp * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun silence(ms: Int): ShortArray = ShortArray(RATE * ms / 1000)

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
        // —— 旧版小游戏场景音（保留兼容） ——
        Cue.START -> join(
            tone(659.3, 90, 0.42, 7.0),
            tone(987.8, 240, 0.5, 4.2)
        )
        Cue.HIT -> join(tone(1046.5, 55, 0.36, 12.0), tone(1318.5, 90, 0.3, 7.0))
        Cue.MISS -> join(tone(300.0, 130, 0.34, 8.0), tone(220.0, 200, 0.3, 5.0))
        Cue.ITEM -> join(tone(784.0, 80, 0.4, 9.0), tone(1174.7, 180, 0.42, 5.0))
        Cue.STAR -> join(
            tone(523.3, 70, 0.4, 8.0), tone(659.3, 70, 0.42, 8.0),
            tone(784.0, 70, 0.44, 8.0), tone(1046.5, 90, 0.46, 7.0),
            tone(1568.0, 420, 0.5, 3.0)
        )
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
        Cue.TAUNT -> join(
            tone(880.0, 75, 0.36, 9.0), tone(739.9, 75, 0.34, 9.0),
            tone(587.3, 80, 0.34, 9.0), tone(440.0, 190, 0.38, 5.0)
        )
        Cue.PUNISH -> join(
            tone(196.0, 110, 0.34, 8.0), tone(123.5, 220, 0.58, 3.2),
            tone(82.4, 320, 0.55, 2.4), tone(61.7, 360, 0.45, 2.0)
        )
        Cue.RAGE -> join(
            tone(523.3, 95, 0.34, 8.0), tone(659.3, 95, 0.34, 8.0),
            tone(784.0, 95, 0.36, 8.0), tone(659.3, 90, 0.32, 9.0),
            tone(880.0, 95, 0.36, 8.0), tone(1046.5, 110, 0.38, 7.0),
            tone(880.0, 90, 0.34, 9.0), tone(987.8, 95, 0.36, 8.0),
            tone(1174.7, 110, 0.38, 7.0), tone(880.0, 90, 0.32, 9.0),
            tone(784.0, 95, 0.34, 8.0), tone(659.3, 95, 0.34, 8.0),
            tone(784.0, 95, 0.36, 8.0), tone(1046.5, 185, 0.4, 5.0)
        )
        // —— 厨房拟声库（V2.0） ——
        // 木勺碰锅沿「哆」：约 110ms，短而软
        Cue.WOOD -> join(
            tone(640.0, 70, 0.4, 26.0),
            noise(55, 0.22, 30.0, 1200.0, seed = 2, lp = 0.55),
            tone(1320.0, 36, 0.12, 44.0)
        )
        // 食材「啵」地合在一起：短促上滑 + 小气泡
        Cue.POP -> join(
            sweep(240.0, 760.0, 130, 0.48, 11.0),
            tone(1180.0, 55, 0.16, 26.0)
        )
        // 拍中蒜头（默认音高；实际用 playGarlic(pitch) 分音高）
        Cue.GARLIC -> garlicPcm(100)
        // 「嘶——哈！」辣到抽气
        Cue.CHILI -> join(
            noise(360, 0.26, 3.4, 1700.0, seed = 3, lp = 0.05),
            sweep(560.0, 420.0, 150, 0.26, 7.0),
            noise(150, 0.24, 7.0, 700.0, seed = 5, lp = 0.25)
        )
        Cue.CHOP -> chopPcm(0)
        // 锅盖掉地上 + 客人叹气：失败也带点喜感
        Cue.COVER -> join(
            tone(540.0, 110, 0.28, 18.0),
            tone(430.0, 150, 0.24, 12.0),
            noise(110, 0.22, 22.0, 900.0, seed = 9, lp = 0.3),
            sweep(320.0, 165.0, 340, 0.3, 4.2)
        )
        // 「嗝～」/ 再来一碗的气声
        Cue.NEXT -> join(
            sweep(105.0, 190.0, 170, 0.55, 7.0),
            sweep(150.0, 110.0, 130, 0.32, 8.0)
        )
        // 开局「开火」：呼一下点着 + 油锅滋啦
        Cue.IGNITE -> join(
            noise(420, 0.26, 2.2, 900.0, seed = 11, lp = 0.55),
            sweep(170.0, 430.0, 420, 0.28, 2.4),
            noise(300, 0.12, 4.5, 1400.0, seed = 13, lp = 0.15)
        )
        Cue.TICK -> join(
            tone(980.0, 40, 0.34, 42.0),
            noise(24, 0.18, 55.0, 1600.0, seed = 4, lp = 0.2)
        )
        // 蒜你狠金蒜：金币脆响
        Cue.GOLD -> join(
            tone(1318.5, 80, 0.36, 10.0), tone(1568.0, 80, 0.38, 10.0),
            tone(2093.0, 280, 0.4, 5.0)
        )
    }

    /** 拍蒜：木杵捣蒜闷响 + 短「嗷」，pitch 由蒜的种类决定（0.75~1.45） */
    private fun garlicPcm(bucket: Int): ShortArray = garlicCache.getOrPut(bucket) {
        val p = bucket / 100.0
        join(
            noise(85, 0.42, 26.0, 1000.0, seed = bucket, lp = 0.5),
            tone(150.0 * p, 130, 0.55, 13.0),
            sweep(430.0 * p, 260.0 * p, 190, 0.34, 6.5)
        )
    }

    /** 连击切菜「哒哒哒」：step 越大越急（间隔 74ms → 34ms） */
    private fun chopPcm(step: Int): ShortArray = chopCache.getOrPut(step) {
        val s = step.coerceIn(0, 4)
        val gap = 74 - s * 10
        val click = {
            join(
                tone(1180.0, 30, 0.3, 60.0),
                noise(26, 0.24, 65.0, 1800.0, seed = 21 + s, lp = 0.35)
            )
        }
        join(click(), silence(gap), click(), silence(gap - 4), click(), silence(gap - 8), click(), silence(gap - 12), click())
    }

    private fun playPcm(pcm: ShortArray) {
        runCatching {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        // USAGE_GAME + CONTENT_TYPE_MUSIC 走媒体音量流，随系统媒体音量调节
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
            track.setVolume(0.9f)
            track.play()
            AndroidLog("play ok state=${track.playState} samples=${pcm.size}")
            // 播放完自动释放
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                runCatching { track.stop(); track.release() }
            }, (pcm.size * 1000L / RATE) + 300)
        }.onFailure { AndroidLog("play failed: ${it.message}") }
    }

    private fun AndroidLog(msg: String) = android.util.Log.d("ChefSound", msg)

    fun play(cue: Cue, force: Boolean = true) {
        if (!force) return
        runCatching { playPcm(shaped(cue)) }
            .onFailure { AndroidLog("play $cue failed: ${it.message}") }
    }

    private fun sceneShaped(pcm: ShortArray): ShortArray {
        val st = styleFor(scene) ?: return pcm
        return shape(pcm, st)
    }

    /** 拍中不同蒜头：不同音高（按 0.1 分档缓存） */
    fun playGarlic(force: Boolean = true, pitch: Float = 1f) {
        if (!force) return
        runCatching {
            val bucket = ((pitch * 10f).roundToInt()).coerceIn(70, 150) * 10
            playPcm(sceneShaped(garlicPcm(bucket)))
        }
    }

    /** 连击切菜声：step 0..4 越来越快 */
    fun playChop(force: Boolean = true, step: Int = 0) {
        if (!force) return
        runCatching { playPcm(sceneShaped(chopPcm(step))) }
    }

    private var loopTrack: AudioTrack? = null

    /** 循环播放一段背景 BGM（暴走模式用），再次调用会先停掉上一段。 */
    @Synchronized
    fun startLoop(cue: Cue, force: Boolean = true, volume: Float = 0.5f) {
        if (!force) return
        stopLoop()
        runCatching {
            val pcm = cache.getOrPut(cue) { render(cue) }
            val track = newTrack(pcm, AudioAttributes.USAGE_GAME, AudioAttributes.CONTENT_TYPE_MUSIC)
            track.setLoopPoints(0, pcm.size, -1)
            track.setVolume(volume)
            track.play()
            loopTrack = track
        }.onFailure { AndroidLog("loop $cue failed: ${it.message}") }
    }

    @Synchronized
    fun stopLoop() {
        runCatching {
            loopTrack?.let { runCatching { it.stop() }; it.release() }
        }
        loopTrack = null
    }

    // —— 极轻的厨房环境底噪：油锅远处滋啦，音量压得很低 ——

    private var ambientTrack: AudioTrack? = null

    private fun ambientPcm(): ShortArray {
        val n = RATE * 3 // 3 秒一循环
        val out = ShortArray(n)
        val rnd = Random(99)
        var prev = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / RATE
            val raw = rnd.nextDouble() * 2 - 1
            prev += (raw - prev) * 0.22
            // 慢慢起伏的滋啦 + 偶尔的细小噼啪
            val sway = 0.55 + 0.25 * sin(2 * PI * 0.4 * t) + 0.12 * sin(2 * PI * 0.9 * t)
            val crackle = if (rnd.nextFloat() < 0.0018f) (rnd.nextFloat() * 0.5f) else 0f
            val s = prev * sway * 0.5 + crackle
            // 首尾淡入淡出，循环处不爆音
            val edge = minOf(1.0, minOf(i, n - 1 - i) / 2200.0)
            out[i] = (s * 0.16 * edge * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    @Synchronized
    fun startAmbient(force: Boolean = true) {
        if (!force) return
        stopAmbient()
        runCatching {
            val pcm = ambientPcm()
            val track = newTrack(pcm, AudioAttributes.USAGE_GAME, AudioAttributes.CONTENT_TYPE_MUSIC)
            track.setLoopPoints(0, pcm.size, -1)
            track.setVolume(0.22f)
            track.play()
            ambientTrack = track
        }.onFailure { AndroidLog("ambient failed: ${it.message}") }
    }

    @Synchronized
    fun stopAmbient() {
        runCatching {
            ambientTrack?.let { runCatching { it.stop() }; it.release() }
        }
        ambientTrack = null
    }

    private fun newTrack(pcm: ShortArray, usage: Int, contentType: Int): AudioTrack {
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(usage).setContentType(contentType).build()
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
        return track
    }
}
