package com.cheffoodie.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** 在线图库里的一张表情（只存元信息，图片按需联网取并缓存） */
data class OnlineItem(
    val cat: String,
    val file: String,
    val path: String
) {
    val url: String get() = OnlineStickers.BASE + "/meme/" + path.split("/").joinToString("/") { Uri.encode(it) }
}

/** 在线搜索结果：命中哪张、来自哪个在线分类、为什么匹配（展示用） */
data class OnlineHit(
    val item: OnlineItem,
    val cat: String,
    val badge: String
)

/**
 * 在线表情搜索：数据源为公开图库 https://meme.smyhub.com（约 50 类 2600+ 张 webp）。
 * 不打包进 APK；清单 memes.json 首次联网拉取后本地缓存 24 小时（过期先尝试刷新，失败回退旧缓存）。
 * 图库没有逐图标题，按「分类名 + 语义标签 + 本地词表意图」匹配在线分类。
 */
object OnlineStickers {
    const val BASE = "https://meme.smyhub.com"

    private const val TTL_MS = 24 * 60 * 60 * 1000L
    private const val MAX_MANIFEST_BYTES = 4 * 1024 * 1024

    private val TAGS: Map<String, List<String>> = mapOf(
        "白色小人" to listOf("白色小人", "小白人", "小人", "白色", "无语", "搞笑", "沙雕", "呆"),
        "白色小人2" to listOf("白色小人", "小人", "白色", "搞笑"),
        "百度贴吧" to listOf("贴吧", "滑稽", "黄脸", "贱贱", "坏笑", "嘲讽", "搞笑", "表情", "阴阳怪气"),
        "不是哥们" to listOf("哥们", "不是哥们", "兄弟", "离谱", "抽象", "搞笑"),
        "程序员" to listOf("程序员", "代码", "编程", "bug", "打工人", "上班", "加班", "摸鱼", "格子衫"),
        "抽象" to listOf("抽象", "沙雕", "搞笑", "斗图", "离谱", "整活", "逆天"),
        "初音猫猫" to listOf("初音", "猫猫", "猫", "二次元", "可爱", "猫娘", "动漫"),
        "大学" to listOf("大学", "校园", "学生", "学习", "考试", "点赞", "早八"),
        "二次元" to listOf("二次元", "动漫", "可爱"),
        "高雅人士企鹅" to listOf("企鹅", "高雅", "动物", "鸟", "搞笑", "高雅人士"),
        "哈基米" to listOf("哈基米", "猫", "猫猫", "小猫", "动物", "萌宠", "可爱"),
        "互联网厂" to listOf("互联网", "大厂", "华为", "上班", "打工人", "加班", "程序员", "裁员"),
        "滑稽" to listOf("滑稽", "黄脸", "表情", "搞笑", "贱贱", "坏笑", "嘲讽", "贴吧", "斜眼"),
        "黄仁勋" to listOf("黄仁勋", "英伟达", "显卡", "芯片", "算力", "ai", "科技"),
        "鸡你太美" to listOf("鸡你太美", "坤坤", "蔡徐坤", "梗", "搞笑", "篮球"),
        "吉伊卡哇" to listOf("吉伊卡哇", "chiikawa", "可爱", "二次元", "动漫", "萌", "宝宝"),
        "计算机编程" to listOf("编程", "代码", "计算机", "程序员", "bug", "打工人", "程序"),
        "建模经济猫" to listOf("猫", "猫猫", "建模", "经济", "动物", "萌宠", "搞笑", "打工人"),
        "金馆长熊猫" to listOf("熊猫头", "熊猫", "金馆长", "贱贱", "搞笑", "斗图", "嘲讽", "表情", "得意"),
        "可爱" to listOf("可爱", "猫", "猫猫", "萌", "动物", "软萌"),
        "酷安" to listOf("酷安", "安卓", "数码", "搞笑", "贱贱", "表情", "手机"),
        "洛克王国" to listOf("洛克王国", "游戏", "童年"),
        "猫猫虫" to listOf("猫猫虫", "猫猫", "猫", "虫", "卡通", "可爱", "动物"),
        "抹茶旦旦" to listOf("抹茶旦旦", "青蛙", "搞笑", "可爱", "卡通", "旦旦"),
        "抹茶旦旦2" to listOf("抹茶旦旦", "青蛙", "搞笑", "可爱", "卡通", "旦旦"),
        "默认分类" to listOf("表情", "搞笑", "默认"),
        "奶龙" to listOf("奶龙", "恐龙", "可爱", "搞笑", "卡通", "动画"),
        "区块链炒币" to listOf("炒币", "区块链", "币圈", "韭菜", "熊猫头", "搞笑", "亏钱"),
        "人机验证" to listOf("人机验证", "验证", "验证码", "加载", "程序员", "搞笑"),
        "圣诞帽" to listOf("圣诞", "圣诞帽", "节日", "快乐"),
        "汤圆酱" to listOf("汤圆酱", "汤圆", "熊猫头", "搞笑", "可爱"),
        "我的世界" to listOf("我的世界", "minecraft", "mc", "游戏", "方块", "像素"),
        "乌龟王八" to listOf("乌龟", "王八", "鳖", "动物", "搞笑", "缩头"),
        "喜羊羊与灰太狼" to listOf("喜羊羊", "灰太狼", "动漫", "童年", "动画"),
        "闲鱼白嫖" to listOf("闲鱼", "白嫖", "贱贱", "搞笑", "省钱", "穷", "二手"),
        "小豆泥" to listOf("小豆泥", "猫", "猫猫", "卡通", "可爱", "动物"),
        "小红书" to listOf("小红书", "种草", "姐妹", "打卡"),
        "小幺鸡" to listOf("小幺鸡", "鸡", "小鸡", "动物", "卡通", "搞笑", "黄色"),
        "兄弟你好香" to listOf("兄弟", "男娘", "抽象", "贱贱", "搞笑", "搞基", "你好香"),
        "熊猫人" to listOf("熊猫头", "熊猫", "表情", "搞笑", "斗图", "贱贱", "熊猫人"),
        "游戏开发" to listOf("游戏开发", "游戏", "程序员", "代码", "打工人"),
        "柚小青" to listOf("柚小青", "卡通", "可爱", "搞笑", "柚子"),
        "植物大战僵尸" to listOf("植物大战僵尸", "游戏", "僵尸", "童年"),
        "ai" to listOf("ai", "人工智能", "大模型", "打工人", "科技", "GPT"),
        "cheems" to listOf("cheems", "狗", "狗狗", "柴犬", "修勾", "doge", "动物", "小狗"),
        "emoji" to listOf("emoji", "表情", "表情符号", "搞笑", "可爱", "黄豆"),
        "happycat" to listOf("猫", "猫猫", "happycat", "卡通", "搞笑", "动物", "萌", "小猫"),
        "momo" to listOf("momo", "可爱", "卡通", "萌", "白色", "团子"),
        "neki猫" to listOf("猫", "猫猫", "neki", "二次元", "卡通", "可爱", "动物", "猫娘"),
        "QQ表情包" to listOf("qq", "表情", "黄脸", "搞笑", "黄豆")
    )

    private class Manifest(val cats: List<Pair<String, List<OnlineItem>>>)

    @Volatile
    private var manifest: Manifest? = null

    private val imgMem = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val lock = Any()

    private fun cacheDir(ctx: Context): File = File(ctx.filesDir, "online_cache").apply { mkdirs() }
    private fun imgDir(ctx: Context): File = File(cacheDir(ctx), "img").apply { mkdirs() }
    private fun manifestFile(ctx: Context): File = File(cacheDir(ctx), "memes.json")
    private fun md5(s: String): String = MessageDigest.getInstance("MD5")
        .digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun httpGet(url: String, connectMs: Int = 6000, readMs: Int = 12000, maxBytes: Int = Int.MAX_VALUE): ByteArray? =
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = connectMs
                readTimeout = readMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 ChefFoodie")
                setRequestProperty("Accept", "*/*")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val len = conn.contentLength
                if (len > maxBytes) return@runCatching null
                conn.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) return@runCatching null
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()

    private fun parse(raw: ByteArray): Manifest? = runCatching {
        val root = JSONObject(String(raw, Charsets.UTF_8))
        val arr = root.optJSONArray("categories") ?: return@runCatching null
        val cats = ArrayList<Pair<String, List<OnlineItem>>>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            val name = c.optString("name").ifBlank { c.optString("id") }
            val itemsArr = c.optJSONArray("items") ?: continue
            val items = ArrayList<OnlineItem>(itemsArr.length())
            for (j in 0 until itemsArr.length()) {
                val o = itemsArr.getJSONObject(j)
                val path = o.optString("path")
                val file = o.optString("file")
                if (path.isNotBlank()) items += OnlineItem(name, file, path)
            }
            if (items.isNotEmpty()) cats += name to items
        }
        if (cats.isEmpty()) null else Manifest(cats)
    }.getOrNull()

    /** 取清单：内存 → 新鲜缓存 → 联网刷新 → 过期缓存兜底；都没有返回 null（= 网络不可用） */
    private fun loadManifest(ctx: Context): Manifest? {
        manifest?.let { return it }
        synchronized(lock) {
            manifest?.let { return it }
            val app = ctx.applicationContext
            val f = manifestFile(app)
            val fresh = f.isFile && System.currentTimeMillis() - f.lastModified() < TTL_MS
            if (fresh) {
                runCatching { f.readBytes() }.getOrNull()?.let { parse(it) }?.let { manifest = it; return it }
            }
            val fetched = httpGet(BASE + "/memes.json", connectMs = 6000, readMs = 12000, maxBytes = MAX_MANIFEST_BYTES)
            if (fetched != null) {
                parse(fetched)?.let {
                    runCatching { f.writeBytes(fetched) }
                    manifest = it
                    return it
                }
            }
            if (f.isFile) {
                runCatching { f.readBytes() }.getOrNull()?.let { parse(it) }?.let { manifest = it; return it }
            }
            return null
        }
    }

    /**
     * 在线搜索：按分类名 + 标签 + 本地意图近义词给在线分类打分，命中的分类轮流取图。
     * 阻塞网络调用，请在 IO 线程使用；返回 Result.failure 表示清单拉不到（断网/超时）。
     */
    fun search(ctx: Context, query: String, limit: Int = 90): Result<List<OnlineHit>> {
        val m = loadManifest(ctx) ?: return Result.failure(IllegalStateException("network"))
        val q = StickerSearch.norm(query)
        if (q.isEmpty()) return Result.success(emptyList())
        val intentWords = StickerSearch.intentsOf(query)
            .flatMap { listOf(it.name) + it.expand }
            .map { StickerSearch.norm(it) }
            .filter { it.length >= 2 }.distinct()

        data class Scored(val cat: String, val items: List<OnlineItem>, val score: Int, val badge: String)

        val scored = m.cats.mapNotNull { (name, items) ->
            val tags = TAGS[name].orEmpty()
            val cn = StickerSearch.norm(name)
            val ntags = tags.map { StickerSearch.norm(it) }
            var score = 0
            var badge = ""
            if (cn.isNotEmpty() && (cn.contains(q) || (q.length >= 2 && q.contains(cn)))) {
                score += 12; badge = name
            }
            for (i in tags.indices) {
                val tn = ntags[i]
                if (tn.isEmpty()) continue
                val hit = tn == q || tn.contains(q) || (q.length >= 2 && q.contains(tn))
                if (hit) {
                    score += if (tn == q) 8 else 6
                    if (badge.isEmpty()) badge = tags[i]
                }
            }
            var extra = 0
            for (w in intentWords) {
                if (cn.contains(w) || ntags.any { it.contains(w) || (w.length >= 2 && w.contains(it) && it.length >= 2) }) extra++
            }
            score += minOf(extra, 3) * 2
            if (score <= 0) null else Scored(name, items, score, badge.ifEmpty { name })
        }.sortedByDescending { it.score }

        if (scored.isEmpty()) return Result.success(emptyList())
        val pos = IntArray(scored.size)
        val out = ArrayList<OnlineHit>(limit)
        var progressed = true
        while (out.size < limit && progressed) {
            progressed = false
            for (i in scored.indices) {
                val s = scored[i]
                if (pos[i] < s.items.size) {
                    out += OnlineHit(s.items[pos[i]++], s.cat, s.badge)
                    progressed = true
                    if (out.size >= limit) break
                }
            }
        }
        return Result.success(out)
    }

    fun peek(url: String): Bitmap? = imgMem.get(url)

    /** 取在线图片字节：内存缓存没有就读磁盘缓存，再没有才联网下载；下载结果落盘复用 */
    fun imageBytes(ctx: Context, url: String): ByteArray? {
        val app = ctx.applicationContext
        val f = File(imgDir(app), md5(url) + ".img")
        if (f.isFile) runCatching { f.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        val data = httpGet(url, connectMs = 8000, readMs = 15000) ?: return null
        if (data.isEmpty()) return null
        runCatching { f.writeBytes(data) }
        return data
    }

    /** 解码在线缩略图（带内存 LRU + 磁盘缓存）；在 IO 线程调用 */
    fun bitmap(ctx: Context, url: String): Bitmap? {
        imgMem.get(url)?.let { return it }
        val data = imageBytes(ctx, url) ?: return null
        val bmp = runCatching { BitmapFactory.decodeByteArray(data, 0, data.size) }.getOrNull() ?: return null
        imgMem.put(url, bmp)
        return bmp
    }
}
