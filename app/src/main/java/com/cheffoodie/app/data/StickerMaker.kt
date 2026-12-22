package com.cheffoodie.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.io.ByteArrayOutputStream

/** 一个 DIY 表情包模板：底图在 assets/stickers/tpl，文字区域用归一化坐标（0..1）标在底图上 */
data class DiyTemplate(
    val id: String,
    val name: String,
    val file: String,
    val tagline: String,
    /** 自动匹配用：文案里出现这些词，这个模板就加分 */
    val cues: List<String>,
    /** 文字区域（相对底图宽高） */
    val region: RectF,
    val color: Int,
    val bold: Boolean = true,
    /** true 居中，false 左对齐（气泡类） */
    val center: Boolean = true,
    /** 文字整体旋转角度（举牌/爆炸贴要歪一点才自然） */
    val rotation: Float = 0f,
    val maxFont: Float,
    val minFont: Float,
    /** 固定前缀（如「无语，和你说不下去」） */
    val prefix: String = "",
    /** 底图自带的固定小字（龙图的「责怪龙」） */
    val fixedLabel: String = ""
) {
    val assetPath: String get() = "stickers/tpl/$file"
}

data class DiyResult(val bitmap: Bitmap, val jpeg: ByteArray)

/**
 * 本地表情包合成：全部用 Android Canvas 画，不联网、不依赖服务端。
 * 输入一句台词 → [rankTemplates] 按语义给模板排序 → [batch] 一次出 6 张 → 用户挑一张发出。
 */
object StickerMaker {

    val templates: List<DiyTemplate> = listOf(
        DiyTemplate(
            id = "longtu", name = "龙图熊猫", file = "longtu.webp",
            tagline = "经典熊猫头，万物皆可责怪",
            cues = listOf("责怪", "无语", "服", "生气", "气", "打工", "老板", "群主", "牛", "嘲讽", "滚", "离谱", "笑", "哈哈", "随便", "哼", "咋", "怎么", "为什么", "又", "真"),
            region = RectF(0.02f, 0.015f, 0.98f, 0.225f),
            color = Color.rgb(17, 17, 17), maxFont = 72f, minFont = 24f,
            fixedLabel = "责怪龙"
        ),
        DiyTemplate(
            id = "jupai", name = "粉毛举牌", file = "jupai.webp",
            tagline = "二次元举牌，应援求带",
            cues = listOf("求带", "大佬", "加油", "冲", "谢谢", "感谢", "收到", "好的", "约", "饭", "举牌", "应援", "生日快乐", "恭喜", "欢迎", "带我", "打call", "行", "可以", "ok"),
            region = RectF(0.465f, 0.15f, 0.955f, 0.60f),
            color = Color.rgb(81, 32, 27), rotation = 17f, maxFont = 54f, minFont = 20f
        ),
        DiyTemplate(
            id = "maoniang", name = "猫猫举牌", file = "maoniang.webp",
            tagline = "猫猫举牌，可爱暴击",
            cues = listOf("可爱", "谢谢", "爱你", "喜欢", "晚安", "早安", "比心", "喵", "贴贴", "萌", "么么", "求", "拜托", "撒娇", "辛苦", "猫"),
            region = RectF(0.2625f, 0.4878f, 0.7125f, 0.7176f),
            color = Color.rgb(72, 110, 173), maxFont = 52f, minFont = 20f
        ),
        DiyTemplate(
            id = "yijian", name = "我的意见如下", file = "yijian.webp",
            tagline = "一本正经发表意见",
            cues = listOf("意见", "建议", "观点", "如何", "评价", "觉得", "看法", "回复", "如下", "吐槽", "点评", "总结", "结论", "方案"),
            region = RectF(0.03f, 0.615f, 0.455f, 0.985f),
            color = Color.rgb(17, 17, 17), maxFont = 84f, minFont = 18f
        ),
        DiyTemplate(
            id = "bazhang", name = "一巴掌", file = "bazhang.webp",
            tagline = "拍醒恋爱脑 / 发疯专用",
            cues = listOf("生气", "气死", "烦", "滚", "打", "揍", "讨厌", "过分", "拍", "一巴掌", "闭嘴", "欠", "怒", "醒醒", "清醒", "疯了"),
            region = RectF(0.03f, 0.70f, 0.97f, 0.975f),
            color = Color.rgb(17, 17, 17), maxFont = 76f, minFont = 34f
        ),
        DiyTemplate(
            id = "wuyu", name = "无语流汗", file = "wuyu.webp",
            tagline = "蓝底汗滴，无语凝噎",
            cues = listOf("无语", "服了", "沉默", "离谱", "麻了", "醉了", "呵呵", "算了", "行吧", "栓q", "乌鱼子", "绝了", "无奈"),
            region = RectF(0.05f, 0.25f, 0.95f, 0.95f),
            color = Color.WHITE, maxFont = 46f, minFont = 22f,
            prefix = "无语，和你说不下去\n"
        ),
        DiyTemplate(
            id = "lvqi", name = "微信绿气泡", file = "lvqi.webp",
            tagline = "像微信消息一样自然",
            cues = listOf("收到", "好的", "ok", "行", "可以", "约饭", "吃", "来", "吗", "在吗", "晚安", "早安", "好", "回复", "聊天", "见面", "出发", "走起", "几点", "哪里"),
            region = RectF(0.14f, 0.16f, 0.92f, 0.89f),
            color = Color.rgb(17, 17, 17), center = false, maxFont = 42f, minFont = 18f
        ),
        DiyTemplate(
            id = "heidi", name = "黑底大字", file = "heidi.webp",
            tagline = "深夜 emo，字字扎心",
            cues = listOf("打工", "上班", "下班", "摸鱼", "摆烂", "累", "困", "emo", "深夜", "人生", "命", "钱", "穷", "不想", "辞职", "干活", "加班", "生活", "理想", "现实"),
            region = RectF(0.08f, 0.10f, 0.92f, 0.90f),
            color = Color.WHITE, maxFont = 74f, minFont = 22f
        ),
        DiyTemplate(
            id = "baozha", name = "爆炸贴", file = "baozha.webp",
            tagline = "震惊体，吃瓜必备",
            cues = listOf("震惊", "卧槽", "我靠", "居然", "竟然", "什么", "天哪", "惊", "离谱", "大新闻", "爆", "发现", "不会吧", "真的假的", "吃瓜"),
            region = RectF(0.18f, 0.21f, 0.82f, 0.79f),
            color = Color.rgb(22, 22, 22), rotation = -4f, maxFont = 56f, minFont = 20f
        ),
        DiyTemplate(
            id = "hongzha", name = "红底黄字", file = "hongzha.webp",
            tagline = "喜庆祝福，土味应援",
            cues = listOf("加油", "恭喜", "发财", "好运", "祝福", "生日", "快乐", "冲", "成功", "上岸", "必胜", "喜庆", "新年", "谢谢", "感谢", "暴富"),
            region = RectF(0.09f, 0.10f, 0.91f, 0.90f),
            color = Color.rgb(255, 228, 92), maxFont = 74f, minFont = 24f
        )
    )

    /** 按文案语义给模板排序：命中词越长、越多越靠前；同分按模板表顺序 */
    fun rankTemplates(text: String): List<DiyTemplate> {
        val n = StickerSearch.norm(text)
        if (n.isEmpty()) return templates
        return templates.mapIndexed { idx, t ->
            var score = 0f
            for (c in t.cues) {
                val cn = StickerSearch.norm(c)
                if (cn.isNotEmpty() && n.contains(cn)) score += cn.length * 2f + 1f
            }
            // 很短的文案（1–4 字）多半是在选情绪：额外照顾命中意图名的模板
            if (n.length <= 6) {
                val intents = StickerSearch.intentsOf(text)
                if (intents.isNotEmpty() && t.cues.any { c -> intents.any { it.name.contains(c) || c.contains(it.name) } }) {
                    score += 2f
                }
            }
            Triple(score, idx, t)
        }.sortedWith(compareByDescending<Triple<Float, Int, DiyTemplate>> { it.first }.thenBy { it.second })
            .map { it.third }
    }

    /** 批量出图用的模板集合：按匹配结果排序后从 offset 开始取 count 个（环形，「换一批」就是挪 offset） */
    fun batch(text: String, offset: Int = 0, count: Int = 6): List<DiyTemplate> {
        val ranked = rankTemplates(text)
        val n = ranked.size
        if (n == 0) return emptyList()
        val start = ((offset % n) + n) % n
        return (0 until minOf(count, n)).map { ranked[(start + it) % n] }
    }

    /**
     * 把台词画到模板上。返回预览位图 + JPEG 字节（直接走聊天图片上传通道）。
     * 失败（底图缺失等）返回 null。
     */
    fun render(ctx: Context, tpl: DiyTemplate, rawText: String): DiyResult? {
        val base = StickerHub.get(ctx).bitmap(tpl.assetPath) ?: return null
        val text = sanitize(rawText)
        if (text.isEmpty()) return null
        val full = tpl.prefix + text

        val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(base, 0f, 0f, null)

        val w = base.width.toFloat()
        val h = base.height.toFloat()
        val region = RectF(
            tpl.region.left * w, tpl.region.top * h,
            tpl.region.right * w, tpl.region.bottom * h
        )
        val regW = region.width().coerceAtLeast(10f)
        val regH = region.height().coerceAtLeast(10f)

        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tpl.color
            typeface = Typeface.create(Typeface.DEFAULT, if (tpl.bold) Typeface.BOLD else Typeface.NORMAL)
            isSubpixelText = true
            textAlign = Paint.Align.LEFT
        }

        // 从最大字号往下试，直到所有行塞进文字区域
        var size = tpl.maxFont.coerceAtMost(regH)
        var lines: List<String> = emptyList()
        var lineH = size * 1.18f
        val maxLines = 4
        while (size >= tpl.minFont) {
            basePaint.textSize = size
            val wrapped = wrap(full, basePaint, regW)
            val lh = size * 1.18f
            if (wrapped.size <= maxLines && wrapped.size * lh <= regH + 1f) {
                lines = wrapped
                lineH = lh
                break
            }
            size -= 2f
        }
        if (lines.isEmpty()) {
            size = tpl.minFont
            basePaint.textSize = size
            lineH = size * 1.18f
            lines = wrap(full, basePaint, regW).take(5)
        }

        val cx = region.centerX()
        val cy = region.centerY()
        canvas.save()
        if (tpl.rotation != 0f) canvas.rotate(tpl.rotation, cx, cy)
        val fm = basePaint.fontMetrics
        val blockH = lines.size * lineH
        var top = cy - blockH / 2f
        for (line in lines) {
            if (line.isNotEmpty()) {
                val tw = basePaint.measureText(line)
                val x = if (tpl.center) cx - tw / 2f else region.left
                // 行高 lineH 内让字形视觉居中：基线 = 行顶 + 行高/2 + (ascent+descent 的修正)
                val baseline = top + lineH / 2f - (fm.ascent + fm.descent) / 2f
                canvas.drawText(line, x, baseline, basePaint)
            }
            top += lineH
        }
        canvas.restore()

        // 底图自带的小字（龙图左下角的「责怪龙」）
        if (tpl.fixedLabel.isNotEmpty()) {
            val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = w * 0.072f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                isSubpixelText = true
            }
            canvas.drawText(tpl.fixedLabel, w * 0.035f, h * 0.952f, lp)
        }

        val baos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.JPEG, 90, baos)
        return DiyResult(out, baos.toByteArray())
    }

    private fun sanitize(raw: String): String =
        raw.replace("\r", "").replace('\n', ' ').replace(Regex("\\s+"), " ").trim().take(40)

    private fun tokensOf(s: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        fun flush() { if (sb.isNotEmpty()) { out.add(sb.toString()); sb.clear() } }
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val c = String(Character.toChars(cp))
            i += Character.charCount(cp)
            if (cp < 128 && (Character.isLetterOrDigit(cp) || c == "#" || c == "+" || c == "'" || c == "-")) {
                sb.append(c)
            } else {
                flush()
                out.add(c)
            }
        }
        flush()
        return out
    }

    private val NO_LINE_START = setOf("，", "。", "！", "？", "、", "；", "：", ",", ".", "!", "?", ";", ":", "）", ")", "」", "》", "…")

    /** 按像素宽度折行：中文逐字、英文按词；尽量不让标点落在行首 */
    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = ArrayList<String>()
        for (para in text.split('\n')) {
            if (para.isBlank()) continue
            val line = StringBuilder()
            fun push() {
                if (line.isNotEmpty()) {
                    lines.add(line.toString())
                    line.clear()
                }
            }
            for (tok in tokensOf(para)) {
                val cand = line.toString() + tok
                if (paint.measureText(cand) <= maxWidth) {
                    line.append(tok)
                    continue
                }
                if (line.isEmpty()) {
                    // 单个英文长词超过一行：按字符硬切
                    for (ch in tok) {
                        if (line.isNotEmpty() && paint.measureText(line.toString() + ch) > maxWidth) push()
                        line.append(ch)
                    }
                    continue
                }
                if (tok in NO_LINE_START) {
                    // 行尾标点允许稍微溢出一点，别让它孤零零跑到下一行行首
                    line.append(tok)
                    push()
                    continue
                }
                push()
                if (paint.measureText(tok) > maxWidth) {
                    for (ch in tok) {
                        if (line.isNotEmpty() && paint.measureText(line.toString() + ch) > maxWidth) push()
                        line.append(ch)
                    }
                } else {
                    line.append(tok)
                }
            }
            push()
        }
        return lines
    }
}
