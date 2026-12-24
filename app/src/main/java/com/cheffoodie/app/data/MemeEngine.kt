package com.cheffoodie.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class MemeResult(val bitmap: Bitmap, val png: ByteArray)

/**
 * 合成引擎（MVP，纯本地）：
 * - 模板从 assets/templates 目录的 .template.json 扫描加载，风格从 assets/styles 目录的 json 扫描加载，均不写死；
 * - 按 slots 填充输入 → Layer 列表（按 zIndex 排序）→ Canvas 叠加绘制 → PNG，宽度上限 512px；
 * - 不做 GIF 逐帧、不做云端模板库 / AI 配字 / 在线商店。
 */
object MemeEngine {

    const val MAX_WIDTH = 512

    @Volatile private var styleCache: List<MemeStyle>? = null
    @Volatile private var templateCache: List<MemeTemplate>? = null
    @Volatile private var hotCache: HotPack? = null

    private fun readAsset(ctx: Context, path: String): String? = runCatching {
        ctx.applicationContext.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }.getOrNull()

    // ---------------- 资源扫描加载 ----------------

    fun styles(ctx: Context): List<MemeStyle> {
        styleCache?.let { return it }
        synchronized(this) {
            styleCache?.let { return it }
            val out = ArrayList<MemeStyle>()
            runCatching {
                val names = ctx.applicationContext.assets.list("styles").orEmpty()
                    .filter { it.endsWith(".json") }.sorted()
                for (n in names) {
                    val text = readAsset(ctx, "styles/$n") ?: continue
                    MemeParser.parseStyle(text)?.let { out.add(it) }
                }
            }
            styleCache = out
            return out
        }
    }

    fun templates(ctx: Context): List<MemeTemplate> {
        templateCache?.let { return it }
        synchronized(this) {
            templateCache?.let { return it }
            val out = ArrayList<MemeTemplate>()
            runCatching {
                val names = ctx.applicationContext.assets.list("templates").orEmpty()
                    .filter { it.endsWith(".template.json") }.sorted()
                for (n in names) {
                    val text = readAsset(ctx, "templates/$n") ?: continue
                    MemeParser.parseTemplate(text)?.let { out.add(it) }
                }
            }
            templateCache = out
            return out
        }
    }

    fun hotPack(ctx: Context): HotPack {
        hotCache?.let { return it }
        synchronized(this) {
            hotCache?.let { return it }
            val text = readAsset(ctx, "stickers/hot_pack.json")
            val hp = if (text != null) MemeParser.parseHotPack(text) else HotPack()
            hotCache = hp
            return hp
        }
    }

    fun template(ctx: Context, id: String): MemeTemplate? = templates(ctx).firstOrNull { it.id == id }

    /**
     * 贴纸库：按分类列出 assets/stickers 下的文件名。
     * category = "all"/"" → hot + tpl 全部；"hot" / "tpl" → 对应目录；其它 → 热门库里该分类的文件名。
     */
    fun getStickers(ctx: Context, category: String = "all"): List<String> = runCatching {
        val am = ctx.applicationContext.assets
        when (category) {
            "", "all" -> am.list("stickers/hot").orEmpty().toList() + am.list("stickers/tpl").orEmpty().toList()
            "hot" -> am.list("stickers/hot").orEmpty().filter { it.endsWith(".webp") }
            "tpl" -> am.list("stickers/tpl").orEmpty().filter { it.endsWith(".webp") }
            else -> StickerHub.get(ctx).hot.filter { it.cat == category }.map { it.file }
        }
    }.getOrDefault(emptyList())

    // ---------------- 搜索 ----------------

    /** source = "hot" | "all"；未知 source 返回空列表 */
    fun searchMemes(
        ctx: Context,
        query: String,
        tags: List<String> = emptyList(),
        source: String = "all"
    ): List<MemeTemplate> = MemeSearch.search(templates(ctx), hotPack(ctx), query, tags, source)

    // ---------------- 合成 ----------------

    private val renderCache = object : LruCache<String, MemeResult>(16 * 1024) {
        override fun sizeOf(key: String, value: MemeResult): Int =
            (value.bitmap.byteCount / 1024).coerceAtLeast(1)
    }

    /** 按槽位显式传参渲染：inputs 的 key 是 slot.id；空槽位跳过，空槽位全空时输出只带底图的图 */
    fun render(
        ctx: Context,
        template: MemeTemplate,
        inputs: Map<String, String>,
        styleId: String? = null
    ): MemeResult? {
        val key = template.id + "|" + (styleId ?: "") + "|" +
            inputs.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" } + "|" + template.slots.size
        renderCache.get(key)?.let { return it }
        val res = runCatching { doRender(ctx, template, inputs, styleId) }.getOrNull() ?: return null
        renderCache.put(key, res)
        return res
    }

    /** 一句话自动分配到各文字槽（单槽整句、两槽按标点拆上下句） */
    fun renderText(ctx: Context, template: MemeTemplate, text: String, styleId: String? = null): MemeResult? =
        render(ctx, template, MemeComposer.distributeText(template, text), styleId)

    private fun color(s: String?, fallback: Int): Int =
        if (s.isNullOrBlank()) fallback else runCatching { Color.parseColor(s) }.getOrDefault(fallback)

    private fun doRender(
        ctx: Context,
        template: MemeTemplate,
        inputs: Map<String, String>,
        styleId: String?
    ): MemeResult? {
        val assets = ctx.applicationContext.assets
        val base = assets.open(template.baseImage).use { BitmapFactory.decodeStream(it) } ?: return null
        val canvasCfg = template.canvas
        val fullW = base.width.toFloat()
        val extraTop = base.height * canvasCfg.extendTop
        val extraBottom = base.height * canvasCfg.extendBottom
        val fullH = (base.height + extraTop + extraBottom).coerceAtLeast(1f)

        val scale = if (fullW > MAX_WIDTH) MAX_WIDTH / fullW else 1f
        val outW = max(1, (fullW * scale).roundToInt())
        val outH = max(1, (fullH * scale).roundToInt())
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.scale(scale, scale)

        // 画布底色（下方加长字幕区时用）
        canvas.drawRect(0f, 0f, fullW, fullH, Paint().apply { color = color(canvasCfg.fill, Color.WHITE) })
        canvas.drawBitmap(base, 0f, extraTop, null)

        val allStyles = styles(ctx)
        val layers = MemeComposer.buildLayers(template, inputs, styleId, allStyles)
        val styleById = allStyles.associateBy { it.id }
        val fallbackStyle = allStyles.firstOrNull() ?: MemeStyle("classic")
        val slotById = template.slots.associateBy { it.id }

        for (layer in layers) {
            val slot = slotById[layer.slotId] ?: continue
            if (layer.type == "text") {
                val style = layer.styleId?.let { styleById[it] } ?: fallbackStyle
                drawTextLayer(canvas, layer, slot, style, fullW, fullH)
            } else {
                drawImageLayer(ctx, canvas, layer, fullW, fullH)
            }
        }

        val baos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return MemeResult(out, baos.toByteArray())
    }

    private fun drawTextLayer(
        canvas: Canvas,
        layer: MemeLayer,
        slot: MemeSlot,
        preset: MemeStyle,
        fullW: Float,
        fullH: Float
    ) {
        val rect = RectF(layer.rect.left * fullW, layer.rect.top * fullH, layer.rect.right * fullW, layer.rect.bottom * fullH)
        val regW = rect.width().coerceAtLeast(20f)
        val regH = rect.height().coerceAtLeast(20f)
        val ref = min(fullW, fullH)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = color(preset.fill, Color.WHITE)
            typeface = Typeface.create(Typeface.DEFAULT, if (preset.bold) Typeface.BOLD else Typeface.NORMAL)
            isSubpixelText = true
            textAlign = Paint.Align.LEFT
        }
        val maxFont = (ref * slot.fontMax * preset.fontScale).coerceAtLeast(8f)
        val minFont = (ref * min(slot.fontMin, slot.fontMax) * preset.fontScale).coerceAtLeast(6f).coerceAtMost(maxFont)
        val maxLines = if (slot.maxLines > 0) slot.maxLines else preset.maxLines

        val fit = MemeText.fit(layer.content, regW, regH, maxFont, minFont, maxLines, preset.lineSpacing) { s, size ->
            fillPaint.textSize = size
            fillPaint.measureText(s)
        }
        val size = fit.size
        fillPaint.textSize = size
        val lineH = fit.lineHeight
        val blockH = fit.lines.size * lineH
        val cx = rect.centerX()
        val cy = rect.centerY()
        val top = cy - blockH / 2f
        val fm = fillPaint.fontMetrics

        val bg = preset.background
        if (bg != null) {
            val maxW = fit.lines.maxOfOrNull { fillPaint.measureText(it) } ?: 0f
            val padX = size * bg.padX
            val padY = size * bg.padY
            val l = if (preset.align == "left") rect.left - padX * 0.6f else cx - maxW / 2f - padX
            val r = if (preset.align == "left") rect.left + maxW + padX * 0.6f else cx + maxW / 2f + padX
            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color(bg.color, 0xB3000000.toInt()) }
            canvas.drawRoundRect(RectF(l, top - padY, r, top + blockH + padY), size * bg.radius, size * bg.radius, bp)
        }

        val strokePaint: Paint? = preset.stroke?.takeIf { it.isNotBlank() }?.let { sc ->
            Paint(fillPaint).apply {
                color = color(sc, Color.BLACK)
                this.style = Paint.Style.STROKE
                strokeWidth = (size * preset.strokeWidth).coerceAtLeast(2f)
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                textSize = size
            }
        }

        val alpha = (255 * layer.transform.opacity.coerceIn(0f, 1f)).roundToInt()
        fillPaint.alpha = alpha
        strokePaint?.alpha = alpha

        canvas.save()
        if (layer.transform.rotation != 0f) canvas.rotate(layer.transform.rotation, cx, cy)

        // 霓虹发光：先画带阴影的填充层，再关掉阴影画清晰描边 + 填充
        val glow = preset.glow
        if (glow != null) {
            fillPaint.setShadowLayer((size * glow.radius).coerceAtLeast(1f), 0f, 0f, color(glow.color, Color.CYAN))
            repeat(glow.layers) {
                drawLines(canvas, fit.lines, fillPaint, preset.align, rect, cx, top, lineH, fm)
            }
            fillPaint.clearShadowLayer()
        }
        strokePaint?.let { drawLines(canvas, fit.lines, it, preset.align, rect, cx, top, lineH, fm) }
        drawLines(canvas, fit.lines, fillPaint, preset.align, rect, cx, top, lineH, fm)
        canvas.restore()
    }

    private fun drawLines(
        canvas: Canvas,
        lines: List<String>,
        paint: Paint,
        align: String,
        rect: RectF,
        cx: Float,
        top: Float,
        lineH: Float,
        fm: Paint.FontMetrics
    ) {
        var y = top
        for (line in lines) {
            if (line.isNotEmpty()) {
                val tw = paint.measureText(line)
                val x = when (align) {
                    "left" -> rect.left
                    "right" -> rect.right - tw
                    else -> cx - tw / 2f
                }
                val baseline = y + lineH / 2f - (fm.ascent + fm.descent) / 2f
                canvas.drawText(line, x, baseline, paint)
            }
            y += lineH
        }
    }

    private fun drawImageLayer(ctx: Context, canvas: Canvas, layer: MemeLayer, fullW: Float, fullH: Float) {
        val bmp = runCatching {
            ctx.applicationContext.assets.open(layer.content).use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return
        val rect = RectF(layer.rect.left * fullW, layer.rect.top * fullH, layer.rect.right * fullW, layer.rect.bottom * fullH)
        val k = min(rect.width() / bmp.width, rect.height() / bmp.height) * layer.transform.scale
        val dw = bmp.width * k
        val dh = bmp.height * k
        val left = rect.centerX() - dw / 2f
        val topPx = rect.centerY() - dh / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = (255 * layer.transform.opacity.coerceIn(0f, 1f)).roundToInt() }
        canvas.save()
        if (layer.transform.rotation != 0f) canvas.rotate(layer.transform.rotation, rect.centerX(), rect.centerY())
        canvas.drawBitmap(bmp, null, RectF(left, topPx, left + dw, topPx + dh), p)
        canvas.restore()
    }
}
