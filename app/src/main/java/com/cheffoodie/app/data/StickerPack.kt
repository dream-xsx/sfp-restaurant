package com.cheffoodie.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import org.json.JSONObject
import java.util.Locale

/**
 * 一张网络热门表情包。
 * 图片与索引都打包在 assets/stickers 里，离线可用，不依赖外网图床。
 */
data class HotSticker(
    val id: String,
    val file: String,
    val title: String,
    val cat: String,
    val tags: List<String>
) {
    val assetPath: String get() = "stickers/hot/$file"
}

/** 搜索结果：命中了什么、为什么排前面（给界面展示「为什么推这张」） */
data class StickerHit(
    val sticker: HotSticker,
    val score: Int,
    val reasons: List<String>
)

/**
 * 表情包搜索的「智能」部分：不是把输入当子串硬匹配，而是先识别意图，再按
 * 「标题原文 > 标签 > 意图近义词 > 单字/二元组重叠 > 类目」分层打分。
 * 例：输入「今天累死了不想上班」→ 命中「摸鱼 / 打工人」意图 → 推「摸摸鱼」「下班时间到了请滚」等。
 */
object StickerSearch {

    /** 意图：cues 是用户可能说的话，expand 是表情包标题/标签里常见的写法 */
    data class Intent(val name: String, val cues: List<String>, val expand: List<String>)

    private val PUNCT = Regex("[\\s\\p{Punct}，。、；：？！“”‘’（）【】《》…—～·]+")

    fun norm(s: String): String = s.lowercase(Locale.ROOT).replace(PUNCT, "")

    private val INTENTS = listOf(
        Intent(
            "无语",
            listOf("无语", "服了", "醉了", "离谱", "沉默", "绝了", "麻了", "呵呵", "行吧", "乌鱼子", "栓q", "无力吐槽", "算我输", "无语子", "服气", "我服"),
            listOf("无语", "服", "沉默", "离谱", "麻", "且慢", "告辞", "呵呵", "素质三连", "不听", "行吧", "绝了")
        ),
        Intent(
            "笑",
            listOf("笑死", "哈哈", "好笑", "搞笑", "开心", "快乐", "嘻嘻", "绷不住", "蚌埠住", "乐死", "逗", "笑", "沙雕", "喜感"),
            listOf("笑", "哈哈", "乐", "喜", "吃瓜", "龇牙", "沙雕", "逗")
        ),
        Intent(
            "哭",
            listOf("想哭", "哭了", "委屈", "难过", "伤心", "破防", "心碎", "emo", "嘤嘤", "泪目", "扎心", "可怜", "无助"),
            listOf("哭", "委屈", "难过", "伤心", "弱小", "可怜", "无助", "嘤", "泪")
        ),
        Intent(
            "穷",
            listOf("穷死", "好穷", "没钱", "吃土", "月光", "买不起", "穷鬼", "要饭", "好贵", "太贵", "穷"),
            listOf("穷", "要饭", "钱", "工资", "买")
        ),
        Intent(
            "摸鱼",
            listOf("摸鱼", "好累", "累死", "困死", "晚安", "摆烂", "躺平", "划水", "不想上班", "不想工作", "偷懒", "歇会", "睡觉", "好困", "累了", "困"),
            listOf("摸鱼", "摸", "睡", "晚安", "困", "躺", "摆烂", "放假", "假期")
        ),
        Intent(
            "打工人",
            listOf("加班", "上班", "下班", "打工", "工作", "老板", "代码", "bug", "需求", "改稿", "产品", "打工人", "搬砖", "开工", "程序员", "写代码", "工资", "画饼"),
            listOf("加班", "上班", "下班", "打工", "代码", "BUG", "bug", "程序员", "老板", "需求", "改", "产品", "群里", "头发", "工作", "工资", "写代码")
        ),
        Intent(
            "生气",
            listOf("生气", "气死", "好气", "烦死", "好烦", "火大", "恼怒", "讨厌", "滚开", "揍", "打你", "过分", "愤怒"),
            listOf("生气", "气", "怒", "烦", "滚", "打死", "凶", "板砖", "出招", "拍", "打死")
        ),
        Intent(
            "震惊",
            listOf("震惊", "卧槽", "我靠", "居然", "竟然", "不会吧", "天哪", "夸张", "惊了", "吓死", "害怕", "什么鬼", "真的假的"),
            listOf("震惊", "居然", "竟然", "危", "害怕", "怕", "不敢", "发现", "无敌")
        ),
        Intent(
            "干饭",
            listOf("好吃", "干饭", "饿了", "好饿", "吃饭", "奶茶", "火锅", "夜宵", "馋", "汉堡", "下午茶", "喝一杯", "饿", "吃啥", "吃"),
            listOf("吃", "饭", "饿", "奶茶", "汉堡", "假期", "筷子", "肉", "吃货")
        ),
        Intent(
            "夸",
            listOf("厉害", "牛啊", "真牛", "牛逼", "很强", "太强", "真棒", "666", "大佬", "佩服", "优秀", "好帅", "带带", "求带", "带飞", "绝绝子", "yyds"),
            listOf("棒", "牛", "帅", "大佬", "强", "found", "厉害", "牛逼", "无敌", "精神", "萌新")
        ),
        Intent(
            "可爱",
            listOf("可爱", "好萌", "卖萌", "爱你", "比心", "么么", "贴贴", "撒娇", "喵喵", "喜欢", "心动了", "萌萌"),
            listOf("可爱", "萌", "爱你", "喜欢", "喵", "敲可爱", "小可爱")
        ),
        Intent(
            "收到",
            listOf("收到", "好的", "好哒", "明白", "可以", "ok", "嗯嗯", "懂了", "知道了", "没问题", "行吧", "安排", "遵命"),
            listOf("好了", "听我说", "收到", "可以", "好哒", "行", "懂", "听我")
        ),
        Intent(
            "拒绝",
            listOf("不要", "不行", "拒绝", "算了", "免谈", "不可以", "别烦", "告辞", "再见", "走了", "不听", "不同意", "不给"),
            listOf("别", "不要", "不改", "不听", "不", "再说", "打死", "告辞", "且慢")
        ),
        Intent(
            "感谢",
            listOf("谢谢", "感谢", "多谢", "谢啦", "辛苦", "感激", "爱了", "太好了", "感动", "贴心"),
            listOf("谢谢", "感谢", "爱你", "喜欢", "抱", "可爱", "棒", "辛苦", "比心", "感动")
        ),
        Intent(
            "疑问",
            listOf("问号", "???", "？？？", "什么情况", "迷茫", "疑惑", "不懂", "为什么", "啥意思", "怎么回"),
            listOf("迷茫", "什么", "？", "?")
        ),
        Intent(
            "吃瓜",
            listOf("吃瓜", "围观", "看戏", "热闹", "前排", "看热闹"),
            listOf("吃瓜", "围观", "听我说")
        ),
        Intent(
            "加油",
            listOf("加油", "冲鸭", "冲啊", "奥利给", "打气", "鼓励", "雄起", "好运", "祝贺", "恭喜", "上岸", "必胜", "生日快乐"),
            listOf("加油", "冲", "精神", "出招", "喜", "帅", "无敌")
        )
    )

    fun intentsOf(text: String): List<Intent> {
        val n = norm(text)
        if (n.isEmpty()) return emptyList()
        // 纯标点（???、？？）归一化后会变空串，不能让它匹配所有输入
        return INTENTS.filter { it.cues.any { c -> val cn = norm(c); cn.isNotEmpty() && n.contains(cn) } }
    }

    /**
     * 搜索：[query] 为空返回全部（按热度顺序）；否则按相关度排序，只留 score > 0 的。
     */
    fun search(query: String, items: List<HotSticker>, limit: Int = 36): List<StickerHit> {
        val q = norm(query)
        if (q.isEmpty()) return items.map { StickerHit(it, 0, emptyList()) }
        val cues = intentsOf(query)

        val hits = ArrayList<StickerHit>()
        items.forEachIndexed { index, item ->
            val titleN = norm(item.title)
            val catN = norm(item.cat)
            val tagN = item.tags.map { norm(it) }
            val hay = titleN + catN + tagN.joinToString("")
            var score = 0
            val reasons = LinkedHashSet<String>()

            // 1) 标题直接包含查询（单字查询也算：猫 / 穷 / 笑）
            if (titleN.contains(q)) {
                score += 14
                reasons += "标题"
            }
            // 2) 二元组重叠：整句输入（如「今天累死了不想上班」）也能捞到相关标题
            if (q.length >= 2) {
                var hit = 0
                val seen = HashSet<String>()
                for (i in 0 until q.length - 1) {
                    val bg = q.substring(i, i + 2)
                    if (seen.add(bg) && hay.contains(bg)) hit++
                }
                score += minOf(hit, 5)
            }
            // 3) 标签直接命中（用户说的是标签词，或标签包住了查询）
            for (t in item.tags) {
                val tn = norm(t)
                if (tn.isEmpty()) continue
                if (q.contains(tn) || tn.contains(q)) {
                    score += 8
                    reasons += t
                }
            }
            // 4) 类目命中：搜「猫」「狗」「熊猫」「打工人」
            if (catN.isNotEmpty() && (q.contains(catN) || catN.contains(q))) {
                score += 8
                reasons += item.cat
            }
            // 5) 意图：标签对齐 + 近义词扩展（每个意图最多算两个近义词，避免一个意图刷满整屏）
            for (c in cues) {
                if (item.tags.any { norm(it) == norm(c.name) }) {
                    score += 7
                    if (reasons.size < 3) reasons += c.name
                }
                var used = 0
                for (kw in c.expand) {
                    if (used >= 2) break
                    val k = norm(kw)
                    if (k.isEmpty()) continue
                    var hit = false
                    if (titleN.contains(k)) {
                        score += 4 + k.length // 越具体（越长）的词越值钱：「哈哈」比「笑」更像在大笑
                        hit = true
                    }
                    if (tagN.any { it.contains(k) }) {
                        score += 4
                        hit = true
                    }
                    if (catN.contains(k)) {
                        score += 2
                        hit = true
                    }
                    if (hit) {
                        used++
                        if (reasons.size < 3) reasons += kw
                    }
                }
            }

            if (score > 0) {
                // 同分时热门（靠前）的排前面：用小数位保留热度顺序
                val ranked = score * 100 - index
                hits += StickerHit(item, ranked, reasons.take(2).toList())
            }
        }
        return hits.sortedByDescending { it.score }.take(limit)
    }
}

/**
 * 表情包仓库：读 assets 索引 + 图片缓存 + 上传字节读取。
 * 单例，首次用 Context 初始化；图片只在第一次用到时解码，LRU 缓存 16MB。
 */
class StickerHub private constructor(private val app: Context) {

    val hot: List<HotSticker> by lazy {
        runCatching {
            val text = app.assets.open("stickers/hot.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONObject(text).optJSONArray("items") ?: return@runCatching emptyList()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val tags = o.optJSONArray("tags")
                HotSticker(
                    id = o.optString("id"),
                    file = o.optString("file"),
                    title = o.optString("title"),
                    cat = o.optString("cat"),
                    tags = if (tags == null) emptyList() else (0 until tags.length()).map { tags.optString(it) }
                )
            }
        }.getOrDefault(emptyList())
    }

    private val cache = object : LruCache<String, Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }

    /** 已经解码过的直接给（Compose 首帧不用闪一下占位） */
    fun peek(path: String): Bitmap? = cache.get(path)

    /** 同步解码；在 IO 线程调用 */
    fun bitmap(path: String): Bitmap? {
        cache.get(path)?.let { return it }
        val bmp = runCatching {
            app.assets.open(path).use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return null
        cache.put(path, bmp)
        return bmp
    }

    fun assetBytes(path: String): ByteArray? = runCatching {
        app.assets.open(path).use { it.readBytes() }
    }.getOrNull()

    fun search(query: String): List<StickerHit> = StickerSearch.search(query, hot)

    fun byId(id: String): HotSticker? = hot.firstOrNull { it.id == id }

    companion object {
        @Volatile
        private var inst: StickerHub? = null

        fun get(ctx: Context): StickerHub =
            inst ?: synchronized(this) {
                inst ?: StickerHub(ctx.applicationContext).also { inst = it }
            }
    }
}
