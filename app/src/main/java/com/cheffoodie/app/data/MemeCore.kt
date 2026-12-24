package com.cheffoodie.app.data

import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * 合成引擎的纯 Kotlin 核心：模板 / 槽位 / 风格预设 / 图层模型 / 文本折行 / 热门与全量搜索。
 * 不依赖任何 Android 类，方便在 JVM 单元测试里直接跑（渲染见 [MemeEngine]）。
 */

// ---------------- 极简 JSON 解析（离线单元测试也能用，不依赖 org.json） ----------------

internal object TinyJson {
    fun parse(src: String): Any? {
        val p = Parser(src)
        val v = p.value()
        p.ws()
        if (!p.eof()) throw IllegalArgumentException("JSON 尾部有多余内容")
        return v
    }

    private class Parser(private val s: String) {
        private var i = 0
        fun eof(): Boolean = i >= s.length
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }

        fun value(): Any? {
            ws()
            if (eof()) throw IllegalArgumentException("JSON 意外结束")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> { lit("true"); true }
                'f' -> { lit("false"); false }
                'n' -> { lit("null"); null }
                else -> if (c == '-' || c.isDigit()) num() else throw IllegalArgumentException("JSON 非法字符 '$c' @$i")
            }
        }

        private fun lit(word: String) {
            if (!s.startsWith(word, i)) throw IllegalArgumentException("JSON 期望 $word @$i")
            i += word.length
        }

        private fun obj(): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            i++ // {
            ws()
            if (i < s.length && s[i] == '}') { i++; return out }
            while (true) {
                ws()
                if (eof() || s[i] != '"') throw IllegalArgumentException("JSON 对象键必须是字符串 @$i")
                val k = str()
                ws()
                if (eof() || s[i] != ':') throw IllegalArgumentException("JSON 缺少冒号 @$i")
                i++
                out[k] = value()
                ws()
                if (eof()) throw IllegalArgumentException("JSON 对象未闭合")
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return out }
                    else -> throw IllegalArgumentException("JSON 对象分隔符错误 @$i")
                }
            }
        }

        private fun arr(): List<Any?> {
            val out = ArrayList<Any?>()
            i++ // [
            ws()
            if (i < s.length && s[i] == ']') { i++; return out }
            while (true) {
                out.add(value())
                ws()
                if (eof()) throw IllegalArgumentException("JSON 数组未闭合")
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return out }
                    else -> throw IllegalArgumentException("JSON 数组分隔符错误 @$i")
                }
            }
        }

        private fun str(): String {
            i++ // "
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (eof()) throw IllegalArgumentException("JSON 转义不完整")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) throw IllegalArgumentException("JSON \\u 转义不完整")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> throw IllegalArgumentException("JSON 未知转义 \\$e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("JSON 字符串未闭合")
        }

        private fun num(): Double {
            val st = i
            if (i < s.length && s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            return s.substring(st, i).toDoubleOrNull() ?: throw IllegalArgumentException("JSON 数字非法 @$st")
        }
    }
}

@Suppress("UNCHECKED_CAST")
private fun Any?.objOrNull(): Map<String, Any?>? = this as? Map<String, Any?>

private fun Any?.listOrNull(): List<Any?>? = this as? List<Any?>

private fun Map<String, Any?>.str(key: String): String = (this[key] as? String) ?: ""

private fun Map<String, Any?>.num(key: String, def: Float): Float =
    (this[key] as? Number)?.toFloat() ?: def

private fun Map<String, Any?>.int(key: String, def: Int): Int =
    (this[key] as? Number)?.toInt() ?: def

private fun Map<String, Any?>.bool(key: String, def: Boolean): Boolean =
    (this[key] as? Boolean) ?: def

private fun Map<String, Any?>.strList(key: String): List<String> =
    this[key].listOrNull()?.mapNotNull { (it as? String)?.takeIf { s -> s.isNotBlank() } } ?: emptyList()

// ---------------- 数据模型 ----------------

/** 归一化矩形（0..1，相对最终画布） */
data class MemeRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class MemeGlow(val color: String, val radius: Float = 0.45f, val layers: Int = 1)

data class MemeBackground(
    val color: String,
    val padX: Float = 0.35f,
    val padY: Float = 0.18f,
    val radius: Float = 0.25f
)

/** 风格预设，来自 assets/styles 目录下的单个 json 文件，不在代码里写死 */
data class MemeStyle(
    val id: String,
    val name: String = id,
    val fill: String = "#FFFFFF",
    val stroke: String? = null,
    val strokeWidth: Float = 0.16f,
    val bold: Boolean = true,
    val glow: MemeGlow? = null,
    val background: MemeBackground? = null,
    val fontScale: Float = 1f,
    val lineSpacing: Float = 1.18f,
    val maxLines: Int = 2,
    val align: String = "center"
)

data class MemeSlot(
    val id: String,
    val type: String = "text",
    val rect: MemeRect,
    val maxChars: Int = 0,
    val defaultStyle: String? = null,
    val maxLines: Int = 0,
    val fontMax: Float = 0.11f,
    val fontMin: Float = 0.035f,
    val rotation: Float = 0f,
    val zIndex: Int = 0
)

data class MemeCanvas(
    val extendTop: Float = 0f,
    val extendBottom: Float = 0f,
    val fill: String = "#FFFFFF"
)

/** 模板：对应 assets/templates/<id>.template.json */
data class MemeTemplate(
    val id: String,
    val baseImage: String,
    val name: String = "",
    val slots: List<MemeSlot> = emptyList(),
    val allowedStyles: List<String>? = null,
    val source: String = "local",
    val tags: List<String> = emptyList(),
    val license: String = "",
    val sourceUrl: String = "",
    val canvas: MemeCanvas = MemeCanvas()
) {
    val displayName: String get() = name.ifBlank { id }
}

data class HotPackItem(
    val templateId: String,
    val label: String,
    val tags: List<String> = emptyList()
)

data class HotPack(
    val updatedAt: String = "",
    val items: List<HotPackItem> = emptyList()
)

/** 图层变换：x / y 是画布归一化坐标下的锚点 */
data class MemeTransform(
    val x: Float = 0f,
    val y: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val opacity: Float = 1f
)

/** 合成图层：按 zIndex 升序绘制 */
data class MemeLayer(
    val type: String,
    val content: String,
    val zIndex: Int = 0,
    val transform: MemeTransform = MemeTransform(),
    val slotId: String = "",
    val rect: MemeRect = MemeRect(0f, 0f, 1f, 1f),
    val styleId: String? = null
)

data class MemeTextFit(
    val size: Float,
    val lines: List<String>,
    val lineHeight: Float
)

// ---------------- 模板 / 风格 / 热榜解析 ----------------

object MemeParser {

    fun parseStyle(json: String): MemeStyle? = runCatching {
        val o = TinyJson.parse(json).objOrNull() ?: return null
        val id = o.str("id").trim()
        if (id.isEmpty()) return null
        val glow = o["glow"].objOrNull()?.let {
            MemeGlow(
                color = it.str("color").ifBlank { "#00E5FF" },
                radius = it.num("radius", 0.45f),
                layers = it.int("layers", 1).coerceIn(1, 4)
            )
        }
        val bg = o["background"].objOrNull()?.let {
            MemeBackground(
                color = it.str("color").ifBlank { "#B3000000" },
                padX = it.num("padX", 0.35f),
                padY = it.num("padY", 0.18f),
                radius = it.num("radius", 0.25f)
            )
        }
        MemeStyle(
            id = id,
            name = o.str("name").ifBlank { id },
            fill = o.str("fill").ifBlank { "#FFFFFF" },
            stroke = o.str("stroke").ifBlank { null },
            strokeWidth = o.num("strokeWidth", 0.16f).coerceIn(0f, 0.5f),
            bold = o.bool("bold", true),
            glow = glow,
            background = bg,
            fontScale = o.num("fontScale", 1f).coerceIn(0.5f, 2f),
            lineSpacing = o.num("lineSpacing", 1.18f).coerceIn(0.8f, 2f),
            maxLines = o.int("maxLines", 2).coerceIn(1, 6),
            align = o.str("align").ifBlank { "center" }
        )
    }.getOrNull()

    /** 缺 id / baseImage 或 JSON 损坏返回 null（调用方跳过，不让整个模板库挂掉） */
    fun parseTemplate(json: String): MemeTemplate? = runCatching {
        val o = TinyJson.parse(json).objOrNull() ?: return null
        val id = o.str("id").trim()
        val base = o.str("baseImage").trim()
        if (id.isEmpty() || base.isEmpty()) return null

        val slots = ArrayList<MemeSlot>()
        o["slots"].listOrNull()?.forEachIndexed { idx, any ->
            val so = any.objOrNull() ?: return@forEachIndexed
            val rect = parseRect(so["rect"])
            val defaultStyle = so.str("defaultStyle").ifBlank { null }
            val slotId = so.str("id").ifBlank { "slot${idx + 1}" }
            slots.add(
                MemeSlot(
                    id = slotId,
                    type = so.str("type").ifBlank { "text" },
                    rect = rect,
                    maxChars = so.int("maxChars", 0).coerceAtLeast(0),
                    defaultStyle = defaultStyle,
                    maxLines = so.int("maxLines", 0).coerceAtLeast(0),
                    fontMax = so.num("fontMax", 0.11f).coerceIn(0.03f, 0.45f),
                    fontMin = so.num("fontMin", 0.035f).coerceIn(0.015f, 0.3f),
                    rotation = so.num("rotation", 0f),
                    zIndex = so.int("zIndex", idx)
                )
            )
        }

        // allowedStyles 优先；否则 styles 非空当 allowedStyles；都没有 = null（默认全部可用）
        val allowed = when {
            o["allowedStyles"] is List<*> -> o.strList("allowedStyles")
            o["styles"] is List<*> && o.strList("styles").isNotEmpty() -> o.strList("styles")
            else -> null
        }
        val canvasObj = o["canvas"].objOrNull()
        MemeTemplate(
            id = id,
            baseImage = base,
            name = o.str("name").trim(),
            slots = slots,
            allowedStyles = allowed?.takeIf { it.isNotEmpty() },
            source = o.str("source").ifBlank { "local" },
            tags = o.strList("tags"),
            license = o.str("license"),
            sourceUrl = o.str("sourceUrl"),
            canvas = MemeCanvas(
                extendTop = canvasObj?.num("extendTop", 0f)?.coerceIn(0f, 1f) ?: 0f,
                extendBottom = canvasObj?.num("extendBottom", 0f)?.coerceIn(0f, 1f) ?: 0f,
                fill = canvasObj?.str("fill")?.ifBlank { "#FFFFFF" } ?: "#FFFFFF"
            )
        )
    }.getOrNull()

    fun parseHotPack(json: String): HotPack = runCatching {
        val o = TinyJson.parse(json).objOrNull() ?: return HotPack()
        val items = ArrayList<HotPackItem>()
        o["items"].listOrNull()?.forEach { any ->
            val io = any.objOrNull() ?: return@forEach
            val tid = io.str("templateId").trim()
            if (tid.isEmpty()) return@forEach
            items.add(
                HotPackItem(
                    templateId = tid,
                    label = io.str("label").ifBlank { tid },
                    tags = io.strList("tags")
                )
            )
        }
        HotPack(updatedAt = o.str("updatedAt"), items = items)
    }.getOrDefault(HotPack())

    private fun parseRect(any: Any?): MemeRect {
        val list = any.listOrNull()
        if (list != null && list.size == 4) {
            val nums = list.map { (it as? Number)?.toFloat() }
            if (nums.all { it != null }) {
                val l = nums[0]!!.coerceIn(0f, 1f)
                val t = nums[1]!!.coerceIn(0f, 1f)
                val r = nums[2]!!.coerceIn(0f, 1f)
                val b = nums[3]!!.coerceIn(0f, 1f)
                if (r > l && b > t) return MemeRect(l, t, r, b)
            }
        }
        return MemeRect(0.05f, 0.8f, 0.95f, 0.96f)
    }
}

// ---------------- 文本处理（纯函数，便于测试） ----------------

object MemeText {

    /** 压缩换行 / 连续空白，去掉首尾空白 */
    fun normalize(raw: String): String =
        raw.replace("\r", "").replace('\n', ' ').replace(Regex("\\s+"), " ").trim()

    /** 超过 maxChars 时截断并补省略号（maxChars<=0 表示不限制） */
    fun truncate(raw: String, maxChars: Int): String {
        val t = normalize(raw)
        if (maxChars <= 0 || t.length <= maxChars) return t
        if (maxChars == 1) return "…"
        var cut = maxChars - 1
        // 不要切在代理对中间
        if (cut > 0 && Character.isHighSurrogate(t[cut - 1])) cut -= 1
        return t.substring(0, cut) + "…"
    }

    /** 按像素宽度逐字折行（中文逐字、英文自然也按字符；保证单字符也能成行不丢字） */
    fun wrap(text: String, maxWidth: Float, measure: (String) -> Float): List<String> {
        val lines = ArrayList<String>()
        for (para in text.split('\n')) {
            val trimmed = para.trim()
            if (trimmed.isEmpty()) continue
            val line = StringBuilder()
            var i = 0
            while (i < trimmed.length) {
                val cp = trimmed.codePointAt(i)
                val ch = String(Character.toChars(cp))
                i += Character.charCount(cp)
                val cand = line.toString() + ch
                if (line.isNotEmpty() && measure(cand) > maxWidth) {
                    lines.add(line.toString().trimEnd())
                    line.clear()
                }
                line.append(ch)
            }
            if (line.isNotEmpty()) lines.add(line.toString().trimEnd())
        }
        return lines
    }

    /** 单行超出宽度时裁掉尾部并补「…」 */
    fun clipLine(line: String, maxWidth: Float, measure: (String) -> Float): String {
        if (measure(line) <= maxWidth) return line
        val sb = StringBuilder()
        var i = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            val ch = String(Character.toChars(cp))
            i += Character.charCount(cp)
            if (measure(sb.toString() + ch + "…") > maxWidth) break
            sb.append(ch)
        }
        val out = sb.toString() + "…"
        return if (out == "…" && measure(out) > maxWidth) out else out
    }

    /**
     * 在 rect 尺寸内自适应字号：从 maxFont 往下试到 minFont，满足行数与高度；
     * 到 minFont 仍放不下就保留 maxLines 行并给最后一行加省略号。
     */
    fun fit(
        text: String,
        maxWidth: Float,
        maxHeight: Float,
        maxFont: Float,
        minFont: Float,
        maxLines: Int,
        lineSpacing: Float,
        measureAt: (String, Float) -> Float
    ): MemeTextFit {
        val linesLimit = maxLines.coerceAtLeast(1)
        val hi = maxFont.coerceAtLeast(minFont)
        var size = hi
        val step = max(1f, (hi - minFont) / 14f)
        while (size >= minFont) {
            val lines = wrap(text, maxWidth) { measureAt(it, size) }
            val lh = size * lineSpacing
            if (lines.size <= linesLimit && lines.size * lh <= maxHeight + 0.5f) {
                return MemeTextFit(size, lines, lh)
            }
            size -= step
        }
        val s = min(minFont, hi)
        val wrapped = wrap(text, maxWidth) { measureAt(it, s) }
        val lh = s * lineSpacing
        val lines = if (wrapped.size <= linesLimit) wrapped else {
            wrapped.take(linesLimit).toMutableList().also { arr ->
                // 有内容被截掉：末行强制带省略号，超宽再裁一次
                arr[arr.lastIndex] = clipLine(arr.last() + "…", maxWidth) { measureAt(it, s) }
            }
        }
        return MemeTextFit(s, lines, lh)
    }
}

// ---------------- 图层装配 ----------------

object MemeComposer {

    /** 生效风格列表：模板 allowedStyles 优先（只留引擎实际加载到的），为空则全部预设可用 */
    fun allowedStyleIds(template: MemeTemplate, styles: List<MemeStyle>): List<String> {
        val all = styles.map { it.id }
        val declared = template.allowedStyles
        if (declared.isNullOrEmpty()) return all
        val filtered = declared.filter { it in all }
        return filtered.ifEmpty { all }
    }

    /** 选定风格：请求的 → 槽位 defaultStyle → 允许列表第一个 */
    fun resolveStyleId(template: MemeTemplate, styleId: String?, styles: List<MemeStyle>): String? {
        val allowed = allowedStyleIds(template, styles)
        if (allowed.isEmpty()) return null
        if (styleId != null && styleId in allowed) return styleId
        val want = template.slots.firstOrNull { it.type == "text" && !it.defaultStyle.isNullOrBlank() }?.defaultStyle
        if (want != null && want in allowed) return want
        return allowed.first()
    }

    /**
     * 按 slots 填充用户输入生成 Layer 列表（按 zIndex 升序）。
     * inputs 的 key 是 slot.id；缺省 / 空白槽位直接跳过（空槽位不报错）。
     */
    fun buildLayers(
        template: MemeTemplate,
        inputs: Map<String, String>,
        styleId: String?,
        styles: List<MemeStyle>
    ): List<MemeLayer> {
        val chosen = resolveStyleId(template, styleId, styles)
        val out = ArrayList<MemeLayer>()
        for (slot in template.slots) {
            val raw = inputs[slot.id] ?: ""
            val content = if (slot.type == "text") MemeText.truncate(raw, slot.maxChars) else raw.trim()
            if (content.isEmpty()) continue
            out.add(
                MemeLayer(
                    type = slot.type,
                    content = content,
                    zIndex = slot.zIndex,
                    transform = MemeTransform(
                        x = slot.rect.centerX,
                        y = slot.rect.centerY,
                        scale = 1f,
                        rotation = slot.rotation,
                        opacity = 1f
                    ),
                    slotId = slot.id,
                    rect = slot.rect,
                    styleId = chosen
                )
            )
        }
        return out.sortedBy { it.zIndex }
    }

    /** 一句话自动分配到各文字槽：单槽整句；两槽按第一个标点拆上下句；更多槽放最后一槽 */
    fun distributeText(template: MemeTemplate, rawText: String): Map<String, String> {
        val text = MemeText.normalize(rawText)
        val textSlots = template.slots.filter { it.type == "text" }.sortedBy { it.rect.top }
        if (textSlots.isEmpty() || text.isEmpty()) return emptyMap()
        if (textSlots.size == 1) return mapOf(textSlots[0].id to text)
        val out = LinkedHashMap<String, String>()
        if (textSlots.size == 2) {
            val m = Regex("[，,。.!！?？;；:：、\\s]+").find(text)
            if (m != null) {
                val a = text.substring(0, m.range.first).trim()
                val b = text.substring(m.range.last + 1).trim()
                if (a.isNotEmpty() && b.isNotEmpty()) {
                    out[textSlots[0].id] = a
                    out[textSlots[1].id] = b
                    return out
                }
            }
        }
        out[textSlots.last().id] = text
        return out
    }
}

// ---------------- 搜索（热门 / 全量） ----------------

object MemeSearch {

    private val PUNCT = Regex("[\\s，。！？、；：,.!?;:\"'“”‘’()（）\\[\\]【】]")

    fun norm(s: String): String = s.lowercase(Locale.ROOT).replace(PUNCT, "")

    private fun hitScore(q: String, terms: List<String>): Int {
        if (q.isEmpty()) return 0
        var score = 0
        for (t in terms) {
            val n = norm(t)
            if (n.isEmpty()) continue
            score += when {
                n == q -> 12 + n.length * 2
                n.length >= 2 && q.contains(n) -> n.length * 2 + 1
                q.length >= 2 && n.contains(q) -> q.length
                else -> 0
            }
        }
        return score
    }

    private fun matchesTags(want: List<String>, terms: List<String>): Boolean =
        want.all { w -> norm(w).let { wn -> wn.isEmpty() || terms.any { norm(it) == wn } } }

    /**
     * source = "hot"：只检索 hot_pack.json 中的模板；
     * source = "all"：检索全量模板元数据（热门条目的 label / tags 也会参与匹配并加权）；
     * 其它未知 source：返回空列表，不抛异常。
     */
    fun search(
        templates: List<MemeTemplate>,
        hotPack: HotPack?,
        query: String,
        tags: List<String> = emptyList(),
        source: String = "all"
    ): List<MemeTemplate> {
        val q = norm(query)
        val hotItems = hotPack?.items.orEmpty()
        val byId = templates.associateBy { it.id }
        if (source == "hot") {
            val scored = ArrayList<Pair<Int, MemeTemplate>>()
            hotItems.forEachIndexed { idx, item ->
                val tpl = byId[item.templateId] ?: return@forEachIndexed
                val terms = listOf(item.label) + item.tags + tpl.name + tpl.tags
                if (!matchesTags(tags, terms)) return@forEachIndexed
                val s = if (q.isEmpty()) 1000 - idx else hitScore(q, terms)
                if (s > 0) scored.add(s to tpl)
            }
            // 同分按热榜顺序（加 1000-idx 已体现）
            return scored.sortedByDescending { it.first }.map { it.second }.distinctBy { it.id }
        }
        if (source != "all") return emptyList()

        val hotByTemplate = hotItems.associateBy { it.templateId }
        val scored = ArrayList<Triple<Int, Int, MemeTemplate>>()
        templates.forEachIndexed { idx, tpl ->
            val hot = hotByTemplate[tpl.id]
            val hotTerms = if (hot == null) emptyList() else listOf(hot.label) + hot.tags
            val baseTerms = listOf(tpl.name, tpl.id) + tpl.tags
            val allTerms = baseTerms + hotTerms
            if (!matchesTags(tags, allTerms)) return@forEachIndexed
            if (q.isEmpty()) {
                // 无关键词：热门条目优先，其余按模板表顺序
                scored.add(Triple(if (hot != null) 1 else 0, -idx, tpl))
            } else {
                val s = hitScore(q, baseTerms) + (hitScore(q, hotTerms) * 3 / 2)
                if (s > 0) scored.add(Triple(s, if (hot != null) 1 else 0, tpl))
            }
        }
        return scored.sortedWith(
            compareByDescending<Triple<Int, Int, MemeTemplate>> { it.first }
                .thenByDescending { it.second }
                .thenBy { templates.indexOf(it.third) }
        ).map { it.third }
    }
}
