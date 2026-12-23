package com.cheffoodie.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * 字幕槽位（多槽模板：顶 / 底 / 居中…），坐标按底图宽高归一化，字号按底图短边比例
 */
data class CaptionSlot(
    val region: RectF,
    val color: Int,
    val stroke: Int = 0,
    /** 描边宽度相对字号的比例 */
    val strokeWidth: Float = 0.15f,
    /** 字号相对底图短边的比例 */
    val font: Float = 0.11f,
    val minFont: Float = 0.045f,
    val maxLines: Int = 2,
    val center: Boolean = true,
    /** 半透明黑底条（亮图也能看清） */
    val highlight: Boolean = false
)

/**
 * 一套合成表情模板（全部是「表情图 + 文字」组合）：
 * - 单文字区模板：assets/stickers/tpl 里的底图 + 归一化文字区域 + 字体参数
 * - 字幕模板（slots 非空）：底图 + 多个字幕槽（顶/底/居中），经典梗图顶底字幕风格
 */
data class DiyTemplate(
    val id: String,
    val name: String,
    val tagline: String,
    val file: String,
    /** 自动匹配用：文案里出现这些词，这个模板就加分 */
    val cues: List<String>,
    /** 文字区域（相对底图宽高的归一化坐标，程序化模板不用） */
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
    val fixedLabel: String = "",
    /** 文字描边色（0 = 不描边；照片/花底图用白描边保证可读） */
    val stroke: Int = 0,
    /** 字幕槽位（顶/底/居中）；为空时走上面的单文字区逻辑 */
    val slots: List<CaptionSlot> = emptyList()
) {
    val assetPath: String get() = "stickers/tpl/$file"
}

data class DiyResult(val bitmap: Bitmap, val jpeg: ByteArray)

/**
 * 本地合成表情：全部用 Android Canvas 画，不联网、不依赖服务端。
 * 输入一句话 → [rankTemplates] 按语义把 70+ 套模板排序 → 一边滑一边出图，点选后发出。
 */
object StickerMaker {

    // ---------------- 模板加载 ----------------

    @Volatile
    private var loadedTemplates: List<DiyTemplate>? = null

    fun templates(ctx: Context): List<DiyTemplate> {
        loadedTemplates?.let { return it }
        return synchronized(this) {
            loadedTemplates?.let { return it }
            val list = ArrayList<DiyTemplate>()
            runCatching {
                val text = ctx.applicationContext.assets.open("stickers/templates.json")
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                val arr = JSONObject(text).optJSONArray("items") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val r = o.optJSONArray("region")
                    val region = if (r != null && r.length() == 4) RectF(
                        r.optDouble(0).toFloat(), r.optDouble(1).toFloat(),
                        r.optDouble(2).toFloat(), r.optDouble(3).toFloat()
                    ) else RectF(0.05f, 0.05f, 0.95f, 0.95f)
                    val cueArr = o.optJSONArray("cues")
                    val cues = if (cueArr == null) emptyList() else (0 until cueArr.length()).map { cueArr.optString(it) }
                    val sArr = o.optJSONArray("slots")
                    val slots = if (sArr == null) emptyList() else (0 until sArr.length()).map { si ->
                        val so = sArr.getJSONObject(si)
                        val sr = so.optJSONArray("region")
                        val sreg = if (sr != null && sr.length() == 4) RectF(
                            sr.optDouble(0).toFloat(), sr.optDouble(1).toFloat(),
                            sr.optDouble(2).toFloat(), sr.optDouble(3).toFloat()
                        ) else RectF(0.05f, 0.05f, 0.95f, 0.95f)
                        CaptionSlot(
                            region = sreg,
                            color = parseColor(so.optString("color"), Color.WHITE),
                            stroke = if (so.has("stroke") && so.optString("stroke").isNotEmpty()) parseColor(so.optString("stroke"), 0) else 0,
                            strokeWidth = so.optDouble("strokeWidth", 0.15).toFloat(),
                            font = so.optDouble("font", 0.11).toFloat(),
                            minFont = so.optDouble("minFont", 0.045).toFloat(),
                            maxLines = so.optInt("maxLines", 2),
                            center = so.optBoolean("center", true),
                            highlight = so.optBoolean("highlight", false)
                        )
                    }
                    list += DiyTemplate(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        tagline = o.optString("tagline"),
                        file = o.optString("file"),
                        cues = cues,
                        region = region,
                        color = parseColor(o.optString("color"), Color.rgb(17, 17, 17)),
                        bold = o.optBoolean("bold", true),
                        center = o.optBoolean("center", true),
                        rotation = o.optDouble("rotation", 0.0).toFloat(),
                        maxFont = o.optDouble("maxFont", 60.0).toFloat(),
                        minFont = o.optDouble("minFont", 20.0).toFloat(),
                        prefix = o.optString("prefix"),
                        fixedLabel = o.optString("fixedLabel"),
                        stroke = if (o.has("stroke") && o.optString("stroke").isNotEmpty()) parseColor(o.optString("stroke"), 0) else 0,
                        slots = slots
                    )
                }
            }
            loadedTemplates = list
            list
        }
    }

    private fun parseColor(s: String, fallback: Int): Int =
        if (s.isBlank()) fallback else runCatching { Color.parseColor(s) }.getOrDefault(fallback)

    // ---------------- 匹配排序 ----------------

    /** 按文案语义给模板排序：命中词越长、越多越靠前；同分按模板表顺序 */
    fun rankTemplates(ctx: Context, text: String): List<DiyTemplate> {
        val all = templates(ctx)
        val n = StickerSearch.norm(text)
        if (n.isEmpty()) return all
        val intents = if (n.length <= 8) StickerSearch.intentsOf(text) else emptyList()
        return all.mapIndexed { idx, t ->
            var score = 0f
            for (c in t.cues) {
                val cn = StickerSearch.norm(c)
                if (cn.isNotEmpty() && n.contains(cn)) score += cn.length * 2f + 1f
            }
            // 短文案（多半是选情绪）：命中意图名的模板额外加分
            if (intents.isNotEmpty() && t.cues.any { c -> intents.any { it.name.contains(c) || c.contains(it.name) } }) {
                score += 2f
            }
            Triple(score, idx, t)
        }.sortedWith(compareByDescending<Triple<Float, Int, DiyTemplate>> { it.first }.thenBy { it.second })
            .map { it.third }
    }

    // ---------------- 渲染入口 ----------------

    private fun sanitize(raw: String): String =
        raw.replace("\r", "").replace('\n', ' ').replace(Regex("\\s+"), " ").trim().take(40)

    private val renderCache = object : LruCache<String, Bitmap>(28 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    /** 只出位图（预览格子用），带 LRU 缓存；可在任意后台线程调用 */
    fun renderBitmap(ctx: Context, tpl: DiyTemplate, rawText: String): Bitmap? {
        val text = sanitize(rawText)
        if (text.isEmpty()) return null
        val key = tpl.id + "|" + text
        renderCache.get(key)?.let { return it }
        val bmp = runCatching { renderImage(ctx, tpl, text) }.getOrNull() ?: return null
        renderCache.put(key, bmp)
        return bmp
    }

    /** 出成品：位图 + JPEG 字节（走现有加密图片消息通道发送） */
    fun render(ctx: Context, tpl: DiyTemplate, rawText: String): DiyResult? {
        val bmp = renderBitmap(ctx, tpl, rawText) ?: return null
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, baos)
        return DiyResult(bmp, baos.toByteArray())
    }

    // ---------------- 图片模板渲染 ----------------

    private fun renderImage(ctx: Context, tpl: DiyTemplate, text: String): Bitmap? {
        val base = StickerHub.get(ctx).bitmap(tpl.assetPath) ?: return null
        val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(base, 0f, 0f, null)
        val w = base.width.toFloat()
        val h = base.height.toFloat()
        if (tpl.slots.isNotEmpty()) {
            renderCaption(canvas, tpl.slots, text, w, h)
            return out
        }
        val full = tpl.prefix + text
        val region = RectF(tpl.region.left * w, tpl.region.top * h, tpl.region.right * w, tpl.region.bottom * h)
        drawFitted(canvas, full, region, tpl.color, tpl.maxFont, tpl.minFont, tpl.center, tpl.rotation, tpl.bold, tpl.stroke, 4)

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
        return out
    }

    // ---------------- 文字自适应绘制 ----------------

    private fun fitLines(
        text: String, paint: Paint, maxWidth: Float, regH: Float,
        maxFont: Float, minFont: Float, maxLines: Int
    ): Triple<Float, List<String>, Float> {
        var size = maxFont.coerceAtMost(regH + 4f)
        while (size >= minFont) {
            paint.textSize = size
            val wrapped = wrapText(text, paint, maxWidth)
            val lh = size * 1.18f
            if (wrapped.size <= maxLines && wrapped.size * lh <= regH + 1f) {
                return Triple(size, wrapped, lh)
            }
            size -= 2f
        }
        val s = minFont
        paint.textSize = s
        return Triple(s, wrapText(text, paint, maxWidth).take(maxLines), s * 1.18f)
    }

    private fun drawFitted(
        canvas: Canvas, text: String, region: RectF,
        color: Int, maxFont: Float, minFont: Float,
        center: Boolean, rotation: Float, bold: Boolean,
        strokeColor: Int, maxLines: Int
    ) {
        val regW = region.width().coerceAtLeast(10f)
        val regH = region.height().coerceAtLeast(10f)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            isSubpixelText = true
            textAlign = Paint.Align.LEFT
        }
        val (size, lines, lineH) = fitLines(text, fill, regW, regH, maxFont, minFont, maxLines)
        fill.textSize = size
        val stroke: Paint? = if (strokeColor != 0) Paint(fill).apply {
            this.color = strokeColor
            style = Paint.Style.STROKE
            strokeWidth = size * 0.16f
            strokeJoin = Paint.Join.ROUND
        }.also { it.textSize = size } else null

        val cx = region.centerX()
        val cy = region.centerY()
        canvas.save()
        if (rotation != 0f) canvas.rotate(rotation, cx, cy)
        val fm = fill.fontMetrics
        val blockH = lines.size * lineH
        var top = cy - blockH / 2f
        for (line in lines) {
            if (line.isNotEmpty()) {
                val tw = fill.measureText(line)
                val x = if (center) cx - tw / 2f else region.left
                val baseline = top + lineH / 2f - (fm.ascent + fm.descent) / 2f
                stroke?.let { canvas.drawText(line, x, baseline, it) }
                canvas.drawText(line, x, baseline, fill)
            }
            top += lineH
        }
        canvas.restore()
    }

    // ---------------- 字幕模板渲染（表情图 + 顶/底/居中字幕） ----------------

    /** 把一句话分给多个字幕槽：两槽时按第一个标点拆成上下两句，没标点就整句放最后一槽 */
    private fun splitForSlots(text: String, n: Int): List<String> {
        if (n <= 1) return listOf(text)
        val out = MutableList(n) { "" }
        if (n == 2) {
            val m = Regex("[，,。.!！?？;；:：、\\s]+").find(text)
            if (m != null) {
                val a = text.substring(0, m.range.first).trim()
                val b = text.substring(m.range.last + 1).trim()
                if (a.isNotEmpty() && b.isNotEmpty()) { out[0] = a; out[1] = b; return out }
            }
        }
        out[n - 1] = text
        return out
    }

    private fun renderCaption(canvas: Canvas, slots: List<CaptionSlot>, text: String, w: Float, h: Float) {
        val parts = splitForSlots(text, slots.size)
        val ref = minOf(w, h)
        for (i in slots.indices) {
            val part = parts.getOrNull(i)?.trim().orEmpty()
            if (part.isEmpty()) continue
            val slot = slots[i]
            val region = RectF(slot.region.left * w, slot.region.top * h, slot.region.right * w, slot.region.bottom * h)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = slot.color
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                isSubpixelText = true
                textAlign = Paint.Align.LEFT
            }
            val padX = if (slot.highlight) region.width() * 0.05f else 0f
            val (size, lines, lineH) = fitLines(
                part, fill, (region.width() - padX * 2f).coerceAtLeast(20f), region.height(),
                ref * slot.font, ref * minOf(slot.minFont, slot.font), slot.maxLines
            )
            fill.textSize = size
            val stroke: Paint? = if (slot.stroke != 0) Paint(fill).apply {
                color = slot.stroke
                style = Paint.Style.STROKE
                strokeWidth = (size * slot.strokeWidth).coerceAtLeast(2f)
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }.also { it.textSize = size } else null
            val fm = fill.fontMetrics
            val cx = region.centerX()
            val blockH = lines.size * lineH
            val top = region.centerY() - blockH / 2f
            if (slot.highlight) {
                val maxW = lines.maxOfOrNull { fill.measureText(it) } ?: 0f
                val padY = size * 0.22f
                val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(168, 0, 0, 0) }
                val l = if (slot.center) cx - maxW / 2f - size * 0.25f else region.left - size * 0.18f
                val r = if (slot.center) cx + maxW / 2f + size * 0.25f else region.left + maxW + size * 0.3f
                canvas.drawRoundRect(RectF(l, top - padY, r, top + blockH + padY), size * 0.2f, size * 0.2f, hp)
            }
            var y = top
            for (line in lines) {
                if (line.isNotEmpty()) {
                    val tw = fill.measureText(line)
                    val x = if (slot.center) cx - tw / 2f else region.left
                    val baseline = y + lineH / 2f - (fm.ascent + fm.descent) / 2f
                    stroke?.let { canvas.drawText(line, x, baseline, it) }
                    canvas.drawText(line, x, baseline, fill)
                }
                y += lineH
            }
        }
    }

    // ---------------- 折行 ----------------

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
    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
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
