package com.cheffoodie.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * 一套合成表情模板：
 * - 图片模板（overlay 为空）：assets/stickers/tpl 里的底图 + 归一化文字区域 + 字体参数
 * - 程序化模板（overlay 非空）：卡片 / 气泡 / 印章 / 小票 / emoji 等，全部 Canvas 现画，不占资源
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
    /** 非空 = 程序化模板，值就是画法 key */
    val overlay: String = "",
    /** emoji 模板用的大字符 */
    val emoji: String = ""
) {
    val assetPath: String get() = "stickers/tpl/$file"
    val isProc: Boolean get() = overlay.isNotEmpty()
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
                        stroke = if (o.has("stroke") && o.optString("stroke").isNotEmpty()) parseColor(o.optString("stroke"), 0) else 0
                    )
                }
            }
            list += PROC_TEMPLATES
            list += EMOJI_TEMPLATES
            loadedTemplates = list
            list
        }
    }

    private fun parseColor(s: String, fallback: Int): Int =
        if (s.isBlank()) fallback else runCatching { Color.parseColor(s) }.getOrDefault(fallback)

    // ---------------- 模板表：程序化卡片 / 气泡 / 印章 / 小票 / 弹窗 ----------------

    private fun proc(
        id: String, name: String, tagline: String, cues: List<String>,
        maxFont: Float = 84f, minFont: Float = 30f, center: Boolean = true, color: Int = Color.rgb(23, 23, 23)
    ) = DiyTemplate(
        id = "p_$id", name = name, tagline = tagline, file = "", cues = cues,
        region = RectF(), color = color, maxFont = maxFont, minFont = minFont,
        center = center, overlay = id
    )

    private val CARDS = listOf("card_white", "card_yellow", "card_red", "card_green", "card_pink",
        "card_blue", "card_purple", "card_orange", "card_neon", "card_gradient")

    private val PROC_TEMPLATES: List<DiyTemplate> = listOf(
        proc("card_white", "白底黑字", "干净百搭，什么话都能放", listOf("好的", "收到", "行", "可以", "ok", "明白", "是的", "对", "确实", "同意")),
        proc("card_yellow", "黄底黑字", "醒目重点，划重点专用", listOf("注意", "小心", "警告", "划重点", "重要", "记住", "别忘了", "重点", "提醒", "必看")),
        proc("card_red", "红底白字", "强烈情绪，禁止/拒绝", listOf("生气", "气死", "怒", "滚", "禁止", "不行", "拒绝", "不许", "警告", "可恶", "过分")),
        proc("card_green", "绿底白字", "OK 收到，稳稳的", listOf("收到", "好的", "可以", "行", "ok", "没问题", "同意", "安排", "明白", "成交", "准了")),
        proc("card_pink", "粉底白字", "甜妹可爱，撒娇专用", listOf("可爱", "喜欢", "爱你", "么么", "贴贴", "撒娇", "卖萌", "比心", "亲亲", "小仙女")),
        proc("card_blue", "蓝底白字", "冷静淡定，看开一点", listOf("冷静", "淡定", "平和", "算了", "无所谓", "没关系", "看开", "佛系", "随缘", "随他去吧")),
        proc("card_purple", "紫底白字", "浪漫心动，温柔夜色", listOf("浪漫", "心动", "梦想", "希望", "温柔", "喜欢", "爱", "未来", "夜色", "晚安")),
        proc("card_orange", "橙底白字", "元气满满，冲就完了", listOf("冲", "加油", "干", "奥利给", "打气", "能量", "元气", "奋斗", "努力", "搞起")),
        proc("card_neon", "黑底荧光字", "深夜 emo，荧光扎心", listOf("emo", "深夜", "孤独", "摆烂", "崩溃", "累了", "心碎", "丧", "绝望", "累了")),
        proc("card_gradient", "渐变紫粉", "梦幻渐变，氛围感拉满", listOf("爱", "喜欢", "浪漫", "心动", "梦想", "美好", "温柔", "甜", "浪漫", "治愈")),
        proc("bubble_white", "白气泡", "像对方发来的一条消息", listOf("好的", "在吗", "你好", "回复", "说话", "聊天", "问", "约", "见面", "听我说"), maxFont = 46f, minFont = 20f),
        proc("bubble_dark", "深色气泡", "深夜收到的一条消息", listOf("晚安", "emo", "回聊", "夜深", "算了", "匿了", "下线", "睡了", "明天见", "在吗"), maxFont = 46f, minFont = 20f, color = Color.WHITE),
        proc("stamp_red", "红章", "官方认证，已阅/作废", listOf("批准", "通过", "同意", "已阅", "确认", "拒绝", "作废", "禁止", "收到", "已读", "已老实", "认证"), maxFont = 76f, minFont = 26f, color = Color.rgb(214, 54, 44)),
        proc("stamp_blue", "蓝章", "盖个章，已读/已下班", listOf("已阅", "通过", "批准", "已读", "已回", "已拒绝", "已下班", "已摆烂", "已佛系", "已老实", "已黑化", "已读不回"), maxFont = 76f, minFont = 26f, color = Color.rgb(43, 108, 224)),
        proc("tag_black", "黑标签", "给这句话贴个标签", listOf("标签", "称号", "认证", "官方", "鉴定", "牌子", "本人", "称号", "认证", "定性"), maxFont = 46f, minFont = 20f, color = Color.WHITE),
        proc("note_yellow", "黄色便签", "记下来，别忘了", listOf("记住", "提醒", "待办", "备忘", "安排", "计划", "打卡", "记得", "账单", "记一下"), maxFont = 60f, minFont = 24f, color = Color.rgb(90, 59, 18)),
        proc("tape_pink", "粉色贴纸", "可可爱爱，贴一下", listOf("可爱", "贴贴", "喜欢", "爱你", "甜", "姐妹", "闺蜜", "公主", "小仙女", "贴纸"), maxFont = 78f, minFont = 28f, color = Color.rgb(255, 79, 143)),
        proc("receipt", "表情小票", "买快乐，请结账", listOf("消费", "工资", "花钱", "穷", "买", "账单", "结账", "请客", "氪金", "买单", "剁手"), maxFont = 48f, minFont = 20f),
        proc("road_sign", "蓝色路牌", "前方到站，继续走", listOf("方向", "出发", "前行", "路", "去哪儿", "路上", "前进", "导航", "回家", "未来"), maxFont = 64f, minFont = 26f, color = Color.WHITE),
        proc("dialog_win", "报错弹窗", "经典弹窗，出 bug 了", listOf("错误", "失败", "崩溃", "无响应", "报错", "bug", "BUG", "加载", "卡死", "死机", "系统", "蓝屏", "404", "异常"), maxFont = 34f, minFont = 16f),
        proc("notify", "通知横幅", "叮，你有一条新消息", listOf("通知", "消息", "提醒", "在吗", "回复", "收到请回复", "来消息", "来电", "叮", "提示"), maxFont = 30f, minFont = 15f, center = false),
        proc("caution", "警示带", "高能预警，慎入", listOf("危险", "小心", "别", "警告", "高能", "注意", "慎重", "避雷", "防坑", "当心"), maxFont = 84f, minFont = 30f),
        proc("megaphone", "红底标语", "举着横幅宣布大事", listOf("宣布", "官方", "通知", "全体", "集合", "重要", "声明", "公告", "号外", "重大"), maxFont = 54f, minFont = 22f, color = Color.WHITE),
        proc("flash", "快讯卡片", "突发！大新闻", listOf("快讯", "重大", "紧急", "突发", "震惊", "大新闻", "官宣", "爆料", "刚刚", "消息"), maxFont = 52f, minFont = 22f)
    )

    // ---------------- 模板表：emoji 大字 + 文案 ----------------

    private val EMOJI_DEFS = listOf(
        Triple("😅", "尴尬流汗", listOf("无语", "尴尬", "流汗", "呵呵", "还行", "好吧", "服了", "无奈")),
        Triple("😂", "笑哭", listOf("笑", "哈哈", "开心", "快乐", "搞笑", "绷不住", "笑死", "乐")),
        Triple("😭", "爆哭", listOf("哭", "难过", "委屈", "伤心", "破防", "泪", "想哭", "心碎")),
        Triple("😡", "气死了", listOf("生气", "气死", "怒", "烦", "可恶", "愤怒", "火大", "暴躁")),
        Triple("🥺", "委屈巴巴", listOf("委屈", "求", "可怜", "求求你", "拜托", "想哭", "卑微", "求求")),
        Triple("🤔", "让我想想", listOf("思考", "疑问", "为什么", "什么", "怎么", "疑惑", "迷茫", "奇怪")),
        Triple("😴", "困成狗", listOf("困", "睡", "晚安", "累了", "熬夜", "好困", "困死", "睡觉")),
        Triple("🙂", "强颜欢笑", listOf("无语", "无奈", "苦笑", "强颜欢笑", "没事", "算了", "行吧", "微笑")),
        Triple("🤡", "小丑竟是我", listOf("小丑", "打脸", "自嘲", "搞笑", "笑话", "傻了", "小丑竟是我", "真香")),
        Triple("💔", "心碎了", listOf("心碎", "失恋", "难过", "分手", "伤心", "破了", "心碎", "破防")),
        Triple("🍚", "干饭人", listOf("吃", "饭", "饿", "干饭", "好吃", "奶茶", "夜宵", "馋")),
        Triple("🐟", "摸鱼中", listOf("摸鱼", "上班", "累", "偷懒", "划水", "困", "摆烂", "打工")),
        Triple("💰", "暴富", listOf("钱", "暴富", "发财", "穷", "工资", "中奖", "搞钱", "财运")),
        Triple("👍", "你真棒", listOf("夸", "棒", "赞", "牛", "厉害", "强", "优秀", "大佬")),
        Triple("🙏", "谢谢老板", listOf("谢谢", "感谢", "老板", "求", "拜托", "辛苦", "感恩", "多谢")),
        Triple("😤", "哼", listOf("生气", "哼", "不服", "气", "烦", "可恶", "火大", "不爽")),
        Triple("🥳", "庆祝一下", listOf("庆祝", "加油", "恭喜", "生日", "成功", "上岸", "开心", "胜利")),
        Triple("😏", "懂的都懂", listOf("懂", "装逼", "得意", "笑了", "呵呵", "懂的都懂", "内涵", "暗示")),
        Triple("😳", "脸红了", listOf("害羞", "脸红", "喜欢", "可爱", "心动", "羞", "害羞", "表白")),
        Triple("🧠", "脑子炸了", listOf("震惊", "崩溃", "烧脑", "复杂", "绝了", "什么", "炸了", "懵")),
        Triple("😎", "大佬墨镜", listOf("帅", "酷", "装逼", "自信", "大佬", "装酷", "拿捏", "霸气")),
        Triple("🥱", "好困啊", listOf("困", "无聊", "累", "睡了", "哈欠", "没劲", "疲", "困死")),
        Triple("😋", "真好吃", listOf("吃", "馋", "好吃", "美味", "香", "干饭", "流口水", "饿")),
        Triple("🤑", "搞钱要紧", listOf("钱", "搞钱", "发财", "工资", "暴富", "有钱", "富", "挣钱")),
        Triple("😱", "吓死了", listOf("吓", "害怕", "震惊", "恐怖", "救命", "怕", "惊", "吓死")),
        Triple("😓", "汗流浃背", listOf("热", "累", "无语", "尴尬", "紧张", "汗水", "流汗", "汗")),
        Triple("🐶", "狗头保命", listOf("狗", "狗头", "保命", "开玩笑", "搞笑", "狗子", "调侃", "狗头保命")),
        Triple("🐱", "猫猫", listOf("猫", "猫咪", "可爱", "喵", "小猫咪", "猫猫", "吸猫", "猫猫头")),
        Triple("🙃", "无语微笑", listOf("无语", "微笑", "呵呵", "服了", "行吧", "倒脸", "无语子", "麻了")),
        Triple("😇", "我很善良", listOf("善良", "微笑", "礼貌", "好人", "和善", "慈祥", "天使", "无辜"))
    )

    private val EMOJI_TEMPLATES: List<DiyTemplate> = EMOJI_DEFS.mapIndexed { i, (em, name, cues) ->
        DiyTemplate(
            id = "e$i", name = "emoji $name", tagline = "大表情 + 一句话，简单直接", file = "",
            cues = cues, region = RectF(), color = Color.rgb(23, 23, 23),
            maxFont = 56f, minFont = 24f, overlay = "emoji", emoji = em
        )
    }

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
        val bmp = runCatching {
            if (tpl.isProc) renderProc(tpl, text) else renderImage(ctx, tpl, text)
        }.getOrNull() ?: return null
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
        val full = tpl.prefix + text
        val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(base, 0f, 0f, null)
        val w = base.width.toFloat()
        val h = base.height.toFloat()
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

    // ---------------- 程序化模板渲染 ----------------

    private fun fill(c: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c; style = Paint.Style.FILL }
    private fun stroke(c: Int, w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = c; style = Paint.Style.STROKE; strokeWidth = w; strokeJoin = Paint.Join.ROUND
    }
    private fun Canvas.rr(l: Float, t: Float, r: Float, b: Float, rad: Float, paint: Paint) {
        drawRoundRect(RectF(l, t, r, b), rad, rad, paint)
    }

    private fun renderProc(tpl: DiyTemplate, text: String): Bitmap? {
        val style = tpl.overlay
        if (style == "emoji") return renderEmoji(tpl, text)
        val w: Int; val h: Int
        when (style) {
            "bubble_white", "bubble_dark" -> { w = 600; h = 400 }
            "receipt" -> { w = 440; h = 580 }
            "road_sign" -> { w = 560; h = 380 }
            "dialog_win" -> { w = 560; h = 340 }
            "notify" -> { w = 560; h = 280 }
            "megaphone" -> { w = 560; h = 320 }
            "flash" -> { w = 560; h = 400 }
            else -> { w = 560; h = 560 }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val W = w.toFloat(); val H = h.toFloat()
        c.drawColor(Color.WHITE)

        when (style) {
            in CARDS -> drawCard(c, style, text, W, H)
            "bubble_white", "bubble_dark" -> drawBubble(c, style == "bubble_dark", text)
            "stamp_red", "stamp_blue" -> drawStamp(c, style == "stamp_blue", text)
            "tag_black" -> drawTag(c, text)
            "note_yellow" -> drawNote(c, text)
            "tape_pink" -> drawTape(c, text)
            "receipt" -> drawReceipt(c, text)
            "road_sign" -> drawRoadSign(c, text)
            "dialog_win" -> drawDialog(c, text)
            "notify" -> drawNotify(c, text)
            "caution" -> drawCaution(c, text)
            "megaphone" -> drawMegaphone(c, text)
            "flash" -> drawFlash(c, text)
            else -> return null
        }
        return out
    }

    private fun drawCard(c: Canvas, style: String, text: String, W: Float, H: Float) {
        val card = RectF(22f, 22f, W - 22f, H - 22f)
        var textColor = Color.rgb(23, 23, 23)
        when (style) {
            "card_white" -> {
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, fill(Color.WHITE))
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, stroke(Color.rgb(230, 223, 211), 4f))
            }
            "card_yellow" -> {
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, fill(Color.rgb(255, 217, 59)))
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, stroke(Color.rgb(232, 185, 0), 5f))
            }
            "card_red" -> {
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, fill(Color.rgb(232, 65, 47)))
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, stroke(Color.rgb(200, 42, 28), 5f))
                textColor = Color.WHITE
            }
            "card_green" -> {
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, fill(Color.rgb(46, 174, 88)))
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, stroke(Color.rgb(35, 145, 72), 5f))
                textColor = Color.WHITE
            }
            "card_pink" -> {
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, fill(Color.rgb(255, 124, 168)))
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, stroke(Color.rgb(242, 100, 151), 5f))
                textColor = Color.WHITE
            }
            "card_blue" -> {
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, fill(Color.rgb(62, 139, 255)))
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, stroke(Color.rgb(42, 114, 224), 5f))
                textColor = Color.WHITE
            }
            "card_purple" -> {
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, fill(Color.rgb(139, 92, 246)))
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, stroke(Color.rgb(117, 70, 224), 5f))
                textColor = Color.WHITE
            }
            "card_orange" -> {
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, fill(Color.rgb(255, 138, 61)))
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, stroke(Color.rgb(229, 115, 43), 5f))
                textColor = Color.WHITE
            }
            "card_neon" -> {
                c.drawColor(Color.rgb(14, 14, 16))
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, stroke(Color.rgb(48, 48, 56), 4f))
                textColor = Color.rgb(215, 255, 63)
            }
            else -> { // card_gradient
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, 0f, W, H, Color.rgb(109, 91, 255), Color.rgb(255, 95, 162), Shader.TileMode.CLAMP)
                }
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, p)
                c.rr(22f, 22f, W - 22f, H - 22f, 46f, stroke(Color.rgb(255, 255, 255).copyAlpha(0.35f), 4f))
                textColor = Color.WHITE
            }
        }
        drawFitted(c, text, RectF(70f, 70f, W - 70f, H - 70f), textColor, 96f, 34f, true, 0f, true, 0, 4)
    }

    private fun Int.copyAlpha(a: Float): Int {
        val alpha = (Color.alpha(this) * a).toInt().coerceIn(0, 255)
        return Color.argb(alpha, Color.red(this), Color.green(this), Color.blue(this))
    }

    private fun drawBubble(c: Canvas, dark: Boolean, text: String) {
        val body = if (dark) Color.rgb(43, 47, 54) else Color.WHITE
        val line = if (dark) Color.rgb(62, 68, 78) else Color.rgb(217, 210, 197)
        val tail = Path().apply {
            moveTo(112f, 314f); lineTo(112f, 374f); lineTo(178f, 326f); close()
        }
        c.drawPath(tail, fill(body))
        c.rr(70f, 50f, 540f, 332f, 40f, fill(body))
        c.rr(70f, 50f, 540f, 332f, 40f, stroke(line, 4f))
        // 小尾巴的描边用两条边补上
        val edge = Path().apply { moveTo(112f, 318f); lineTo(112f, 372f); lineTo(174f, 328f) }
        c.drawPath(edge, stroke(line, 4f))
        drawFitted(c, text, RectF(104f, 78f, 506f, 308f), if (dark) Color.WHITE else Color.rgb(23, 23, 23), 46f, 20f, true, 0f, true, 0, 4)
    }

    private fun drawStamp(c: Canvas, blue: Boolean, text: String) {
        val col = if (blue) Color.rgb(43, 108, 224) else Color.rgb(214, 54, 44)
        val cx = 260f; val cy = 260f
        c.save()
        c.rotate(-12f, cx, cy)
        c.drawCircle(cx, cy, 214f, stroke(col, 18f))
        c.drawCircle(cx, cy, 184f, stroke(col, 5f))
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = col; textSize = 25f; textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText("★ 表情包认证 ★", cx, 132f, tp)
        drawFitted(c, text, RectF(104f, 168f, 416f, 386f), col, 78f, 26f, true, 0f, true, 0, 3)
        tp.textSize = 24f
        c.drawText(if (blue) "· 专 用 章 ·" else "· 已 阅 ·", cx, 424f, tp)
        c.restore()
    }

    private fun drawTag(c: Canvas, text: String) {
        c.rr(24f, 112f, 536f, 228f, 58f, fill(Color.rgb(23, 23, 26)))
        c.drawCircle(66f, 170f, 12f, fill(Color.rgb(255, 212, 59)))
        drawFitted(c, text, RectF(96f, 126f, 512f, 214f), Color.WHITE, 46f, 20f, true, 0f, true, 0, 2)
    }

    private fun drawNote(c: Canvas, text: String) {
        c.drawColor(Color.rgb(238, 234, 224))
        c.rr(54f, 72f, 506f, 500f, 10f, fill(Color.rgb(255, 242, 168)))
        // 便签横线
        var y = 168f
        while (y < 480f) {
            c.drawLine(86f, y, 474f, y, stroke(Color.rgb(240, 224, 138), 2f))
            y += 56f
        }
        // 胶带
        c.save()
        c.rotate(-3f, 280f, 64f)
        c.rr(196f, 42f, 364f, 88f, 6f, fill(Color.rgb(232, 214, 160)))
        c.restore()
        drawFitted(c, text, RectF(88f, 112f, 472f, 470f), Color.rgb(90, 59, 18), 62f, 24f, true, 0f, true, 0, 4)
    }

    private fun drawTape(c: Canvas, text: String) {
        val out = stroke(Color.rgb(255, 111, 165), 8f).apply {
            pathEffect = DashPathEffect(floatArrayOf(20f, 14f), 0f)
        }
        c.rr(40f, 40f, 520f, 520f, 46f, out)
        val heart = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 157, 191); textSize = 42f }
        c.drawText("♥", 92f, 122f, heart)
        heart.textAlign = Paint.Align.RIGHT
        c.drawText("♥", 468f, 492f, heart)
        drawFitted(c, text, RectF(88f, 96f, 472f, 464f), Color.rgb(255, 79, 143), 82f, 28f, true, 0f, true, 0, 4)
    }

    private fun drawReceipt(c: Canvas, text: String) {
        c.drawColor(Color.rgb(239, 235, 226))
        val paper = Path().apply {
            moveTo(40f, 40f); lineTo(400f, 40f); lineTo(400f, 520f)
            var x = 400f
            var up = true
            while (x > 40f) {
                val nx = (x - 20f).coerceAtLeast(40f)
                lineTo(x - 10f, if (up) 536f else 520f)
                lineTo(nx, 520f)
                x = nx; up = !up
            }
            close()
        }
        c.drawPath(paper, fill(Color.WHITE))
        val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(138, 131, 119); textSize = 30f; textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        c.drawText("表 情 包 小 票", 220f, 100f, hp)
        val dash = stroke(Color.rgb(190, 183, 170), 2.5f).apply { pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f) }
        c.drawLine(64f, 124f, 376f, 124f, dash)
        c.drawLine(64f, 486f, 376f, 486f, dash)
        drawFitted(c, text, RectF(66f, 150f, 374f, 466f), Color.rgb(30, 30, 30), 50f, 20f, true, 0f, true, 0, 4)
        val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(154, 147, 136); textSize = 15f; textAlign = Paint.Align.CENTER }
        c.drawText("* 凭此小票可兑换快乐 *", 220f, 512f, fp)
    }

    private fun drawRoadSign(c: Canvas, text: String) {
        c.rr(26f, 26f, 534f, 354f, 36f, fill(Color.rgb(44, 107, 224)))
        c.rr(48f, 48f, 512f, 332f, 24f, stroke(Color.WHITE, 6f))
        drawFitted(c, text, RectF(72f, 72f, 488f, 308f), Color.WHITE, 66f, 26f, true, 0f, true, 0, 3)
    }

    private fun drawDialog(c: Canvas, text: String) {
        c.drawColor(Color.rgb(12, 123, 120))
        c.drawRect(30f, 34f, 530f, 310f, fill(Color.rgb(201, 201, 201)))
        c.rr(30f, 34f, 530f, 76f, 0f, fill(Color.rgb(10, 36, 106)))
        val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(80f, 0f, 520f, 0f, Color.rgb(10, 36, 106), Color.rgb(42, 110, 224), Shader.TileMode.CLAMP)
        }
        c.drawRect(82f, 34f, 530f, 76f, grad)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 19f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText("表情包.exe", 48f, 63f, tp)
        drawFitted(c, text, RectF(54f, 96f, 506f, 246f), Color.rgb(17, 17, 17), 36f, 16f, true, 0f, true, 0, 4)
        // 确定按钮
        c.drawRect(404f, 258f, 508f, 294f, fill(Color.rgb(201, 201, 201)))
        c.drawRect(404f, 258f, 508f, 294f, stroke(Color.rgb(110, 110, 110), 2f))
        val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(17, 17, 17); textSize = 18f; textAlign = Paint.Align.CENTER }
        c.drawText("确 定", 456f, 282f, bp)
    }

    private fun drawNotify(c: Canvas, text: String) {
        c.drawColor(Color.rgb(242, 242, 247))
        c.rr(20f, 44f, 540f, 236f, 28f, fill(Color.WHITE))
        c.rr(48f, 80f, 140f, 172f, 20f, fill(Color.rgb(255, 122, 69)))
        val ip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 50f; textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText("表", 94f, 154f, ip)
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(142, 142, 147); textSize = 21f }
        c.drawText("表情包 · 刚刚", 164f, 108f, title)
        drawFitted(c, text, RectF(164f, 122f, 514f, 214f), Color.rgb(17, 17, 17), 32f, 16f, false, 0f, true, 0, 3)
    }

    private fun drawCaution(c: Canvas, text: String) {
        c.drawColor(Color.rgb(255, 212, 0))
        drawStripeBand(c, 0f, 74f)
        drawStripeBand(c, 486f, 560f)
        drawFitted(c, text, RectF(56f, 108f, 504f, 452f), Color.rgb(20, 20, 20), 88f, 30f, true, 0f, true, 0, 4)
    }

    private fun drawStripeBand(c: Canvas, top: Float, bottom: Float) {
        c.save()
        c.clipRect(0f, top, 560f, bottom)
        c.drawRect(0f, top, 560f, bottom, fill(Color.rgb(20, 20, 20)))
        val yp = fill(Color.rgb(255, 212, 0))
        var x = -120f
        while (x < 640f) {
            val p = Path().apply {
                moveTo(x, bottom); lineTo(x + 30f, bottom); lineTo(x + 30f + 60f, top); lineTo(x + 60f, top); close()
            }
            c.drawPath(p, yp)
            x += 64f
        }
        c.restore()
    }

    private fun drawMegaphone(c: Canvas, text: String) {
        c.drawColor(Color.WHITE)
        // 横幅两头的小三角
        c.drawPath(Path().apply { moveTo(64f, 236f); lineTo(34f, 276f); lineTo(64f, 276f); close() }, fill(Color.rgb(183, 35, 29)))
        c.drawPath(Path().apply { moveTo(496f, 84f); lineTo(526f, 84f); lineTo(496f, 44f); close() }, fill(Color.rgb(183, 35, 29)))
        c.rr(46f, 84f, 514f, 236f, 16f, fill(Color.rgb(228, 50, 43)))
        val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 224, 110); textSize = 30f }
        c.drawText("★", 76f, 128f, star)
        star.textAlign = Paint.Align.RIGHT
        c.drawText("★", 484f, 212f, star)
        drawFitted(c, text, RectF(84f, 98f, 476f, 224f), Color.WHITE, 54f, 22f, true, 0f, true, 0, 3)
    }

    private fun drawFlash(c: Canvas, text: String) {
        c.drawColor(Color.rgb(243, 239, 232))
        c.rr(28f, 84f, 532f, 372f, 26f, fill(Color.WHITE))
        c.rr(28f, 84f, 532f, 372f, 26f, stroke(Color.rgb(230, 222, 210), 3f))
        c.rr(28f, 50f, 190f, 114f, 14f, fill(Color.rgb(228, 50, 43)))
        val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 38f; textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText("快讯", 109f, 96f, bp)
        drawFitted(c, text, RectF(56f, 134f, 504f, 346f), Color.rgb(20, 20, 20), 54f, 22f, true, 0f, true, 0, 4)
    }

    // ---------------- emoji 模板渲染 ----------------

    private fun renderEmoji(tpl: DiyTemplate, text: String): Bitmap {
        val W = 560; val H = 640
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.rr(8f, 8f, W - 8f, H - 8f, 36f, stroke(Color.rgb(238, 232, 222), 5f))

        val ep = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 250f
            textAlign = Paint.Align.CENTER
        }
        val fm = ep.fontMetrics
        val baseline = 272f - (fm.ascent + fm.descent) / 2f
        c.drawText(tpl.emoji, W / 2f, baseline, ep)

        drawFitted(c, text, RectF(46f, 446f, W - 46f, H - 40f), Color.rgb(23, 23, 23), 58f, 24f, true, 0f, true, 0, 3)
        return out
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
