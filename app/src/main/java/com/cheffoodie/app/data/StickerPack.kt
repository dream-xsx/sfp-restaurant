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

    // 搜索用的归一化字段：每张只算一次，两千张的库也不会在输入时卡顿
    val nTitle: String by lazy { StickerSearch.norm(title) }
    val nCat: String by lazy { StickerSearch.norm(cat) }
    val nTags: List<String> by lazy { tags.map { StickerSearch.norm(it) } }
    val nHay: String by lazy { nTitle + nCat + nTags.joinToString("") }
}

/** 搜索结果：命中了什么、为什么排前面（给界面展示「为什么推这张」） */
data class StickerHit(
    val sticker: HotSticker,
    val score: Int,
    val reasons: List<String>
)

/**
 * 表情包搜索的「智能」部分：不是把输入当子串硬匹配，而是先识别意图，再按
 * 「标题原文 > 标签 > 类目 > 意图近义词扩展 > 二元组重叠」分层打分。
 * 例：输入「今天累死了不想上班」→ 识别出 摸鱼 / 打工人 / 摆烂 → 推「摸摸鱼」「下班时间到了请滚」等。
 */
object StickerSearch {

    /** 意图：cues 是用户可能说的话，expand 是表情包标题/标签里常见的写法 */
    data class Intent(val name: String, val cues: List<String>, val expand: List<String>)

    private val PUNCT = Regex("[\\s\\p{Punct}，。、；：？！“”‘’（）【】《》…—～·]+")

    fun norm(s: String): String = s.lowercase(Locale.ROOT).replace(PUNCT, "")

    val INTENTS: List<Intent> by lazy {
        STICKER_INTENT_DEFS.map { def ->
            // 意图名本身也算 cue（搜「笑」「穷」「烦」直接命中），再并上常用词大词表
            val cues = (listOf(def.name) + def.cues + STICKER_EASY_CUES[def.name].orEmpty())
                .map { norm(it) }.filter { it.isNotEmpty() }.distinct()
            val expand = def.expand.map { e -> norm(e) }.filter { e -> e.isNotEmpty() }.distinct()
            Intent(def.name, cues, expand)
        }
    }

    private val BY_NAME: Map<String, Intent> by lazy { INTENTS.associateBy { it.name } }

    /** 结果太少时至少补到这个数（相关意图 → 单字重叠 → 热门兜底），保证常见词都有结果 */
    private const val MIN_RESULTS = 24

    /** 单字重叠时忽略的高频虚字，避免「的/了/我」这种字谁都沾一点 */
    private const val STOP_CHARS = "的了我你他她它是都在有和就不也吗呢啊吧呀哦嗯好很太真要会能可将把被让给这那哪个些么一二三四五六七八九十"

    fun intentsOf(text: String): List<Intent> {
        val n = norm(text)
        if (n.isEmpty()) return emptyList()
        // 纯标点（???、？？）归一化后会变空串，不能让它匹配所有输入
        return INTENTS.filter { it.cues.any { c -> c.isNotEmpty() && (n.contains(c) || (n.length >= 2 && c.length > n.length && c.length - n.length <= 2 && c.contains(n))) } }
    }

    /**
     * 搜索：[query] 为空返回全部（按热度顺序，最多 limit 条）；否则按相关度排序。
     * 分层：① 标题/标签/类目/二元组/意图近义词直接命中；② 不够时用语义相邻的意图再捞一轮；
     * ③ 还不够用单字重叠补；④ 再不够用热门表情兜底。所以常见词基本都有可用结果。
     * 调用方可在后台线程调用；单次约 1~5ms（两千张的库）。
     */
    fun search(query: String, items: List<HotSticker>, limit: Int = 300): List<StickerHit> {
        val q = norm(query)
        if (q.isEmpty()) return items.take(limit).map { StickerHit(it, 0, emptyList()) }
        val cues = intentsOf(query)
        val n = items.size
        val scores = IntArray(n)
        val reasons = arrayOfNulls<List<String>>(n)
        var hitCount = 0

        // ① 直接命中
        for (i in 0 until n) {
            val (s, r) = directScore(items[i], q, cues)
            if (s > 0) {
                scores[i] = s
                reasons[i] = r
                hitCount++
            }
        }

        // ② 语义相邻意图：换个说法找同类表情（分数封顶，永远排在直接命中后面）
        if (hitCount < MIN_RESULTS && cues.isNotEmpty()) {
            val related = cues.flatMap { STICKER_RELATED[it.name].orEmpty() }
                .mapNotNull { BY_NAME[it] }.distinct()
            if (related.isNotEmpty()) {
                for (i in 0 until n) {
                    if (scores[i] > 0) continue
                    if (hitCount >= 90) break
                    val (s, _) = directScore(items[i], q, related)
                    if (s > 0) {
                        scores[i] = minOf(12, (s * 3) / 5 + 1)
                        reasons[i] = related.firstOrNull { r -> r.expand.any { k -> items[i].nHay.contains(k) } }
                            ?.let { r -> listOf(r.name) }
                        hitCount++
                    }
                }
            }
        }

        // ③ 单字重叠：查询里任意一个有意义的汉字出现在标题/标签/类目里就算相关（如「海龟」→ 带「海」的图）
        //    只对汉字生效，且数量封顶，避免英文/常见字把整库都捞出来
        if (hitCount < MIN_RESULTS && q.length >= 2 && q.all { it in '\u4e00'..'\u9fff' }) {
            val chars = q.toCharArray().filter { it !in STOP_CHARS }.distinct().take(4)
            if (chars.isNotEmpty()) {
                for (i in 0 until n) {
                    if (scores[i] > 0) continue
                    if (hitCount >= 64) break
                    val hay = items[i].nHay
                    val shared = chars.count { hay.contains(it) }
                    if (shared > 0) {
                        scores[i] = minOf(9, shared * 3)
                        reasons[i] = listOf("相关")
                        hitCount++
                    }
                }
            }
        }

        val out = ArrayList<StickerHit>(hitCount + MIN_RESULTS)
        for (i in 0 until n) {
            if (scores[i] > 0) out += StickerHit(items[i], scores[i] * 100 - i, reasons[i] ?: emptyList())
        }
        if (out.size < limit) {
            // ④ 热门兜底：再少也先把最热门的补上，保证界面有东西可点
            for (i in 0 until n) {
                if (out.size >= minOf(limit, maxOf(MIN_RESULTS, 12))) break
                if (scores[i] > 0) continue
                out += StickerHit(items[i], -i - 1, emptyList())
            }
        }
        return out.sortedByDescending { it.score }.take(limit)
    }

    /** 单条打分的直接命中部分（返回 分数 与 命中原因） */
    private fun directScore(item: HotSticker, q: String, cues: List<Intent>): Pair<Int, List<String>> {
        val titleN = item.nTitle
        val catN = item.nCat
        val tagN = item.nTags
        val hay = item.nHay
        var score = 0
        val reasons = LinkedHashSet<String>()

        // 1) 标题直接包含查询（单字查询也算：猫 / 穷 / 笑）
        if (titleN.contains(q)) {
            score += 14
            reasons += "标题"
        }
        // 1b) 标题/类目正好就是整个查询（搜「线条小狗」「熊猫头」「猫猫」时本类目必须排最前）
        if (titleN == q || catN == q) {
            score += 36
            if (catN == q && reasons.size < 3) reasons += item.cat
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
        // 3) 标签直接命中（用户说的是标签词，或标签包住了查询；单字查询也允许命中标签）
        for (i in item.tags.indices) {
            val tn = tagN[i]
            if (tn.isEmpty()) continue
            if (q.contains(tn)) {
                score += 8
                if (reasons.size < 3) reasons += item.tags[i]
            } else if (tn.length >= 2 && tn.contains(q)) {
                score += if (q.length == 1) 4 else 8
                if (reasons.size < 3) reasons += item.tags[i]
            }
        }
        // 4) 类目命中：搜「猫」「狗」「熊猫」「打工人」
        if (catN.isNotEmpty() && (q.contains(catN) || (catN.length >= 2 && catN.contains(q)))) {
            score += 8
            if (reasons.size < 3) reasons += item.cat
        }
        // 5) 意图：标签对齐 + 近义词扩展（每个意图最多算 3 个近义词，避免一个意图刷满整屏）
        for (c in cues) {
            if (item.tags.any { it == c.name }) {
                score += 7
                if (reasons.size < 3) reasons += c.name
            }
            var used = 0
            for (k in c.expand) {
                if (used >= 3) break
                var hit = false
                if (titleN.contains(k)) {
                    score += 4 + minOf(k.length, 6) // 越具体（越长）的词越值钱：「哈哈」比「笑」更像在大笑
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
                    if (reasons.size < 3) reasons += k
                }
            }
        }
        return score to reasons.take(2).toList()
    }
}

/**
 * 收藏夹里的一条展示数据：path 既可能是 assets 相对路径（热门库），
 * 也可能是应用私有目录里的绝对路径（DIY 合成 / 聊天里收藏的图）。
 * key 用来判断「这张是不是已收藏」：hot:<id> / diy:<模板>|<文案> / chat:<photo>。
 */
data class FavSticker(
    val id: String,
    val label: String,
    val path: String,
    val key: String
)

/**
 * 表情包仓库：读 assets 索引 + 图片缓存 + 上传字节读取。
 * 单例，首次用 Context 初始化；图片只在第一次用到时解码，LRU 缓存 24MB。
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

    private val byIdMap: Map<String, HotSticker> by lazy { hot.associateBy { it.id } }

    private val cache = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }

    /** 已经解码过的直接给（Compose 首帧不用闪一下占位） */
    fun peek(path: String): Bitmap? = cache.get(path)

    /** 同步解码；在 IO 线程调用。绝对路径 = 收藏夹私有文件，其余 = assets */
    fun bitmap(path: String): Bitmap? {
        cache.get(path)?.let { return it }
        val bmp = runCatching {
            if (path.startsWith("/")) BitmapFactory.decodeFile(path)
            else app.assets.open(path).use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return null
        cache.put(path, bmp)
        return bmp
    }

    fun assetBytes(path: String): ByteArray? = runCatching {
        if (path.startsWith("/")) java.io.File(path).takeIf { it.isFile }?.readBytes()
        else app.assets.open(path).use { it.readBytes() }
    }.getOrNull()

    /** 收藏记录 → 展示数据；文件丢了（被清理/旧版本残留）就跳过 */
    fun favSticker(ctx: Context, rec: FavRecord): FavSticker? = if (rec.type == "hot") {
        byId(rec.id)?.let { FavSticker(it.id, rec.label.ifBlank { it.title }, it.assetPath, rec.key) }
    } else {
        val f = java.io.File(ctx.filesDir, "fav_stickers/" + rec.file)
        if (rec.file.isNotBlank() && f.isFile) FavSticker(rec.id, rec.label, f.absolutePath, rec.key) else null
    }

    fun search(query: String, limit: Int = 300, items: List<HotSticker> = hot): List<StickerHit> =
        StickerSearch.search(query, items, limit)

    fun byId(id: String): HotSticker? = byIdMap[id]

    companion object {
        @Volatile
        private var inst: StickerHub? = null

        fun get(ctx: Context): StickerHub =
            inst ?: synchronized(this) {
                inst ?: StickerHub(ctx.applicationContext).also { inst = it }
            }
    }
}
