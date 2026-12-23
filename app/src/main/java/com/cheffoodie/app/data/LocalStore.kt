package com.cheffoodie.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * 表情收藏夹里的一条：热门库的图只记 id，DIY / 聊天里收藏的图会把字节落到私有目录。
 * type = "hot"（assets 里的热门表情）或 "file"（fav_stickers/ 下的自定义图）
 */
data class FavRecord(
    val type: String,
    val id: String,
    val key: String,
    val label: String,
    val file: String
)

/**
 * 本机存储：厨房档案、菜品、订单、头像等。
 * 相册选中的图片会被复制进应用私有目录，避免授权失效后图片丢失。
 */
class LocalStore(private val ctx: Context) {

    private val prefs = ctx.getSharedPreferences("chef_foodie", Context.MODE_PRIVATE)

    /**
     * 小游戏计分机制版本：V2.7 起改了拍蒜分值/进度换算与排行榜（同玩家可多条记录），旧榜成绩不再可比。
     * 升级后第一件事就是把本机的最高分/关卡/上一局纪录清空一次（服务端那份由 server.js 同时迁移清空）。
     */
    private fun migrateArcadeRule() {
        if (prefs.getInt("arcade_rule", 0) >= ARCADE_RULE_VERSION) {
            if (prefs.getLong("arcade_rule_at", 0L) <= 0L) {
                prefs.edit().putLong("arcade_rule_at", System.currentTimeMillis()).apply()
            }
            return
        }
        prefs.edit()
            .putString("arcade_best", "{}")
            .putString("arcade_level", "{}")
            .putString("arcade_last", "{}")
            .putInt("arcade_rule", ARCADE_RULE_VERSION)
            .putLong("arcade_rule_at", System.currentTimeMillis())
            .apply()
    }

    /** 计分改版生效时刻：比这更早写进云端榜的旧成绩，客户端这边也一律不再显示（服务端同时会清一次） */
    fun arcadeRuleAt(): Long = prefs.getLong("arcade_rule_at", 0L)

    init {
        migrateArcadeRule()
    }

    var role: Role
        get() = runCatching { Role.valueOf(prefs.getString("role", "NONE")!!) }.getOrDefault(Role.NONE)
        set(v) = prefs.edit().putString("role", v.name).apply()

    var nickName: String
        get() = prefs.getString("nick", "") ?: ""
        set(v) = prefs.edit().putString("nick", v).apply()

    var soundOn: Boolean
        get() = prefs.getBoolean("sound", true)
        set(v) = prefs.edit().putBoolean("sound", v).apply()

    /** 哐哐吃「吃相」样式：0 原味不画嘴 / 1 鼓腮 / 2 小口 / 3 圆润大嘴 */
    var catchMouth: Int
        get() = prefs.getInt("catch_mouth", 1).coerceIn(0, 3)
        set(v) = prefs.edit().putInt("catch_mouth", v.coerceIn(0, 3)).apply()

    var serverUrl: String
        get() = prefs.getString("server", DEFAULT_SERVER) ?: DEFAULT_SERVER
        set(v) = prefs.edit().putString("server", v).apply()

    var lastCode: String
        get() = prefs.getString("code", "") ?: ""
        set(v) = prefs.edit().putString("code", v).apply()

    /** 开发模式：默认关闭，打开后才露出实验性设置 */
    var devMode: Boolean
        get() = prefs.getBoolean("dev_mode", false)
        set(v) = prefs.edit().putBoolean("dev_mode", v).apply()

    /** 最近用过的热门表情包 id（最多 12 个，新的在前） */
    fun loadRecentStickers(): List<String> =
        (prefs.getString("recent_stickers", "") ?: "")
            .split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(12)

    fun pushRecentSticker(id: String) {
        if (id.isBlank()) return
        val next = (listOf(id) + loadRecentStickers().filter { it != id }).take(12)
        prefs.edit().putString("recent_stickers", next.joinToString(",")).apply()
    }

    // ---------- 表情收藏夹 ----------

    private val favDir: File get() = File(ctx.filesDir, "fav_stickers").apply { mkdirs() }

    /** 收藏夹文件（私有目录，卸载才清；收藏的自定义表情按 md5 命名） */
    fun favFile(name: String): File = File(favDir, name)

    fun loadFavorites(): List<FavRecord> = runCatching {
        val raw = prefs.getString("fav_stickers_v2", "") ?: ""
        if (raw.isBlank()) emptyList() else {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                FavRecord(
                    type = o.optString("type"),
                    id = o.optString("id"),
                    key = o.optString("key"),
                    label = o.optString("label"),
                    file = o.optString("file")
                )
            }.filter { it.key.isNotBlank() && (it.type == "hot" || it.type == "file") }
        }
    }.getOrDefault(emptyList())

    private fun saveFavorites(list: List<FavRecord>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().apply {
                put("type", r.type); put("id", r.id); put("key", r.key)
                put("label", r.label); put("file", r.file)
            })
        }
        prefs.edit().putString("fav_stickers_v2", arr.toString()).apply()
    }

    /** 新收藏的排最前 */
    private fun putFavorite(rec: FavRecord, after: List<FavRecord>): List<FavRecord> {
        val next = (listOf(rec) + after.filter { it.key != rec.key }).take(200)
        saveFavorites(next)
        return next
    }

    fun addHotFavorite(id: String, label: String): List<FavRecord> =
        putFavorite(FavRecord("hot", id, "hot:$id", label.ifBlank { "表情包" }, ""), loadFavorites())

    /**
     * 把一张自定义表情存进收藏夹（DIY 合成 / 聊天里收藏的表情）。
     * 同一个 key 重复收藏直接替换；文件按「key+内容」哈希命名，避免误删别的记录在用的图。
     */
    fun addFileFavorite(key: String, label: String, bytes: ByteArray, ext: String = "jpg"): List<FavRecord>? = runCatching {
        if (bytes.isEmpty()) return@runCatching null
        val cleanExt = ext.lowercase().let { if (it == "jpeg") "jpg" else it }.takeIf { it in listOf("jpg", "png", "webp") } ?: "jpg"
        val md5 = java.security.MessageDigest.getInstance("MD5")
            .digest(key.toByteArray(Charsets.UTF_8) + bytes)
            .joinToString("") { "%02x".format(it) }.take(20)
        val name = "fav_$md5.$cleanExt"
        favFile(name).writeBytes(bytes)
        putFavorite(FavRecord("file", name, key, label.ifBlank { "我的表情" }, name), loadFavorites())
    }.getOrNull()

    fun removeFavorite(key: String): List<FavRecord> {
        val cur = loadFavorites()
        cur.filter { it.key == key && it.type == "file" && it.file.isNotBlank() }
            .forEach { rec -> runCatching { favFile(rec.file).delete() } }
        val next = cur.filter { it.key != key }
        saveFavorites(next)
        return next
    }

    // ---------- 用户手动隐藏（单张 / 整类）：不再出现在网格、搜索、最近使用和收藏里 ----------

    fun loadHiddenStickers(): Pair<Set<String>, Set<String>> = runCatching {
        val raw = prefs.getString("hidden_stickers_v1", "") ?: ""
        if (raw.isBlank()) return@runCatching emptySet<String>() to emptySet()
        val o = JSONObject(raw)
        val ids = o.optJSONArray("ids")
        val cats = o.optJSONArray("cats")
        val s1 = if (ids == null) emptySet() else (0 until ids.length()).map { ids.optString(it) }.filter { it.isNotBlank() }.toSet()
        val s2 = if (cats == null) emptySet() else (0 until cats.length()).map { cats.optString(it) }.filter { it.isNotBlank() }.toSet()
        s1 to s2
    }.getOrDefault(emptySet<String>() to emptySet())

    fun saveHiddenStickers(ids: Set<String>, cats: Set<String>) {
        val o = JSONObject()
        o.put("ids", JSONArray(ids.toList()))
        o.put("cats", JSONArray(cats.toList()))
        prefs.edit().putString("hidden_stickers_v1", o.toString()).apply()
    }

    /** 菜品照片上传云端：依赖开发模式，默认关闭 */
    var cloudPhotos: Boolean
        get() = prefs.getBoolean("cloud_photos", false)
        set(v) = prefs.edit().putBoolean("cloud_photos", v).apply()

    /** 已应用到的菜单价格版本，用来做一次性改价迁移 */
    var menuVersion: Int
        get() = prefs.getInt("menu_version", 0)
        set(v) = prefs.edit().putInt("menu_version", v).apply()

    /** 做菜过程小游戏：可选开启，关掉就是原来的两键出餐 */
    var cookGame: Boolean
        get() = prefs.getBoolean("cook_game", true)
        set(v) = prefs.edit().putBoolean("cook_game", v).apply()

    /**
     * 小游戏最高分：{游戏 id: 分数}。
     * 一直是本地即写即记，云端那份是「另外再报一次」——断网也能照常玩。
     */
    fun loadArcade(): Map<String, Int> = runCatching {
        val raw = prefs.getString("arcade_best", null)
        if (raw.isNullOrBlank()) emptyMap() else {
            val o = JSONObject(raw)
            o.keys().asSequence().associateWith { o.optInt(it) }
        }
    }.getOrDefault(emptyMap())

    fun saveArcade(best: Map<String, Int>) {
        val o = JSONObject()
        best.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString("arcade_best", o.toString()).apply()
    }

    /** 小游戏最高的「到达关卡」：{游戏 id: 关卡} */
    fun loadArcadeLevel(): Map<String, Int> = runCatching {
        val raw = prefs.getString("arcade_level", null)
        if (raw.isNullOrBlank()) emptyMap() else {
            val o = JSONObject(raw)
            o.keys().asSequence().associateWith { o.optInt(it) }
        }
    }.getOrDefault(emptyMap())

    fun saveArcadeLevel(levels: Map<String, Int>) {
        val o = JSONObject()
        levels.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString("arcade_level", o.toString()).apply()
    }

    // ---------- 小游戏 V2.0：今日营业额 / 上一局分数 ----------
    private fun todayKey(): String =
        java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())

    private fun ensureDaily() {
        if (prefs.getString("arcade_daily_day", "") != todayKey()) {
            prefs.edit()
                .putString("arcade_daily_day", todayKey())
                .putInt("arcade_daily_rev", 0)
                .putInt("arcade_daily_nodes", 0)
                .apply()
        }
    }

    /** 今日营业额（跨天自动清零），1 分 = 1 块 */
    fun dailyRevenue(): Int {
        ensureDaily()
        return prefs.getInt("arcade_daily_rev", 0)
    }

    /** 今日已达成的老板节点数（0..4） */
    fun dailyNodes(): Int {
        ensureDaily()
        return prefs.getInt("arcade_daily_nodes", 0)
    }

    fun saveDailyRevenue(rev: Int, nodes: Int) {
        prefs.edit()
            .putString("arcade_daily_day", todayKey())
            .putInt("arcade_daily_rev", rev.coerceAtLeast(0))
            .putInt("arcade_daily_nodes", nodes.coerceIn(0, 4))
            .apply()
    }

    /**
     * 消耗性道具库存：{道具 id: 数量}。
     * 道具只在获得的当天有效：跨天后上一天的道具作废清零，不保留、不累积。
     */
    fun loadArcadeItems(): Map<String, Int> = runCatching {
        val day = prefs.getString("arcade_items_day", "") ?: ""
        if (day != todayKey()) {
            if (prefs.contains("arcade_items") || day.isNotEmpty()) {
                prefs.edit()
                    .remove("arcade_items")
                    .putString("arcade_items_day", todayKey())
                    .apply()
            }
            return@runCatching emptyMap<String, Int>()
        }
        val raw = prefs.getString("arcade_items", null)
        if (raw.isNullOrBlank()) emptyMap() else {
            val o = JSONObject(raw)
            o.keys().asSequence().associateWith { o.optInt(it) }.filter { it.value > 0 }
        }
    }.getOrDefault(emptyMap())

    fun saveArcadeItems(items: Map<String, Int>) {
        val o = JSONObject()
        items.forEach { (k, v) -> if (v > 0) o.put(k, v) }
        prefs.edit()
            .putString("arcade_items", o.toString())
            .putString("arcade_items_day", todayKey())
            .apply()
    }

    /** 今天已经发过奖励的节点数（跟 daily_nodes 同步，用于按天轮换的奖励文案） */
    fun todayKeyString(): String = todayKey()

    /** 各游戏上一局的分数：{游戏 id: 分数}，用于「差 X 分超过上一局」 */
    fun loadArcadeLast(): Map<String, Int> = runCatching {
        val raw = prefs.getString("arcade_last", null)
        if (raw.isNullOrBlank()) emptyMap() else {
            val o = JSONObject(raw)
            o.keys().asSequence().associateWith { o.optInt(it) }
        }
    }.getOrDefault(emptyMap())

    fun saveArcadeLast(last: Map<String, Int>) {
        val o = JSONObject()
        last.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString("arcade_last", o.toString()).apply()
    }

    /**
     * 各游戏的「通关记录」：{游戏 id: 首次通关时间}。
     * 有通关记录的游戏才会在开局说明页露出「无尽模式」开关（默认隐藏）。
     */
    fun loadArcadeCleared(): Set<String> = runCatching {
        val raw = prefs.getString("arcade_cleared", null)
        if (raw.isNullOrBlank()) emptySet() else {
            val o = JSONObject(raw)
            o.keys().asSequence().toSet()
        }
    }.getOrDefault(emptySet())

    fun saveArcadeCleared(cleared: Set<String>) {
        val o = JSONObject()
        cleared.forEach { k -> o.put(k, System.currentTimeMillis()) }
        prefs.edit().putString("arcade_cleared", o.toString()).apply()
    }

    /**
     * 接单从「闯关」改成单关无尽之后，那款游戏的「关卡」一栏存的是坚持秒数。
     * 老记录里还是第几关，直接显示会变成「最长 0:07」这种鬼东西 —— 升上来清一次。
     */
    fun migrateCatchLevel() {
        if (prefs.getBoolean("arcade_catch_secs", false)) return
        val lv = loadArcadeLevel()
        if ((lv["catch"] ?: 0) > 0) saveArcadeLevel(lv + ("catch" to 0))
        prefs.edit().putBoolean("arcade_catch_secs", true).apply()
    }

    // ---------- GitHub 发布凭据 ----------
    // 令牌用 Keystore 加密后存，明文不落盘；仓库名不是秘密，直接存

    var githubRepo: String
        get() = prefs.getString("gh_repo", "") ?: ""
        set(v) = prefs.edit().putString("gh_repo", v).apply()

    fun saveGithubToken(token: String) {
        if (token.isBlank()) {
            prefs.edit().remove("gh_token").apply()
            return
        }
        val enc = runCatching { KeystoreBox.encrypt(token.toByteArray(Charsets.UTF_8)) }.getOrNull() ?: return
        prefs.edit().putString("gh_token", android.util.Base64.encodeToString(enc, android.util.Base64.NO_WRAP)).apply()
    }

    fun loadGithubToken(): String {
        val raw = prefs.getString("gh_token", null) ?: return ""
        return runCatching {
            val bytes = android.util.Base64.decode(raw, android.util.Base64.NO_WRAP)
            String(KeystoreBox.decrypt(bytes) ?: return "", Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun savePantry(p: Pantry) = prefs.edit().putString("pantry", p.toJson().toString()).apply()

    fun loadPantry(): Pantry? = prefs.getString("pantry", null)
        ?.let { runCatching { Pantry.from(JSONObject(it)) }.getOrNull() }

    fun saveKitchen(k: Kitchen) = prefs.edit().putString("kitchen", k.toJson().toString()).apply()

    fun loadKitchen(): Kitchen? = prefs.getString("kitchen", null)
        ?.let { runCatching { Kitchen.from(JSONObject(it)) }.getOrNull() }

    fun saveDishes(list: List<Dish>) {
        prefs.edit().putString("dishes", JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()).apply()
    }

    fun loadDishes(): List<Dish> {
        val raw = prefs.getString("dishes", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Dish.from(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun saveOrders(list: List<Order>) {
        prefs.edit().putString("orders", JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()).apply()
    }

    fun loadOrders(): List<Order> {
        val raw = prefs.getString("orders", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Order.from(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    /** 把相册选中的图复制到私有目录，返回本地路径 */
    fun importPhoto(uri: Uri): String? = runCatching {
        val dir = File(ctx.filesDir, "dish_photos").apply { mkdirs() }
        val target = File(dir, "dish_${UUID.randomUUID().toString().take(8)}.jpg")
        ctx.contentResolver.openInputStream(uri)!!.use { input ->
            target.outputStream().use { out -> input.copyTo(out) }
        }
        target.absolutePath
    }.getOrNull()

    /** 删掉导入的临时图。只允许删 dish_photos 目录里的文件，防止路径写错误删 */
    fun deletePhoto(path: String) {
        runCatching {
            val f = File(path)
            if (f.parentFile?.name == "dish_photos") f.delete()
        }
    }

    /**
     * 待发图片先落盘一份。
     *
     * 只放内存里的话，进程被系统杀掉（后台待久了很常见）重试就找不到字节，
     * 点一下重试只是原地再失败一次 —— 在用户眼里就是「点了没反应」。
     */
    fun savePendingPhoto(id: String, bytes: ByteArray) {
        runCatching {
            val dir = File(ctx.filesDir, "pending_chat").apply { mkdirs() }
            File(dir, id + ".jpg").writeBytes(bytes)
        }
    }

    fun pendingPhoto(id: String): ByteArray? = runCatching {
        val f = File(File(ctx.filesDir, "pending_chat"), id + ".jpg")
        if (f.isFile && f.length() > 0) f.readBytes() else null
    }.getOrNull()

    fun deletePendingPhoto(id: String) {
        runCatching { File(File(ctx.filesDir, "pending_chat"), id + ".jpg").delete() }
    }

    /**
     * 上传前压缩：长边不超过 [maxSide]，JPEG [quality]。
     * 原图动辄几 MB，直接传会卡住上传也更费流量。
     */
    fun compressForUpload(path: String, maxSide: Int = 900, quality: Int = 82): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) return@runCatching null

        val sample = maxOf(1, minOf(bounds.outWidth, bounds.outHeight) / maxSide)
        val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return@runCatching null

        val scale = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
        } else bmp

        ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }
    }.getOrNull()

    fun clearAll() {
        prefs.edit().clear().apply()
        File(ctx.filesDir, "dish_photos").deleteRecursively()
        File(ctx.filesDir, "chat").deleteRecursively()
    }

    // ---------- 聊天的几个开关与游标 ----------

    /** 输入框上方的快捷招呼语：嫌占地方的人可以收起来 */
    var chatQuick: Boolean
        get() = prefs.getBoolean("chat_quick", true)
        set(v) = prefs.edit().putBoolean("chat_quick", v).apply()

    /** 后台消息通知：需要常驻一条安静的通知，由前台服务盯着聊天 */
    var chatNotify: Boolean
        get() = prefs.getBoolean("chat_notify", true)
        set(v) = prefs.edit().putBoolean("chat_notify", v).apply()

    /** 已经看到哪一条了。按房间分别记，换厨房不会把未读算歪 */
    fun chatSeenSeq(code: String): Long =
        prefs.getLong("chat_seen_" + code.uppercase(), 0L)

    fun saveChatSeen(code: String, seq: Long) {
        prefs.edit().putLong("chat_seen_" + code.uppercase(), seq).apply()
    }

    /** 后台通知推到哪一条了。和「已读」分开记，否则推完就等于已读，红点永远不亮 */
    fun chatNotifySeq(code: String): Long =
        prefs.getLong("chat_notify_" + code.uppercase(), 0L)

    fun saveChatNotifySeq(code: String, seq: Long) {
        prefs.edit().putLong("chat_notify_" + code.uppercase(), seq).apply()
    }

    /**
     * 本机在这间厨房里用过的所有昵称。
     *
     * 未读数和通知都得靠「这条是不是我自己发的」来筛。只拿当前昵称比会漏：
     * 改过名之后，自己早先发的那几条 from 还是旧名，会被当成对方的，红点凭空多一条。
     */
    fun ownNames(code: String): Set<String> =
        prefs.getStringSet("chat_own_" + code.uppercase(), emptySet())?.toSet().orEmpty()

    fun addOwnName(code: String, name: String) {
        val n = name.trim()
        if (code.isBlank() || n.isEmpty()) return
        val key = "chat_own_" + code.uppercase()
        val now = prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (now.add(n)) prefs.edit().putStringSet(key, now).apply()
    }

    // ---------- 聊天密钥（每人一份，Keystore 加密后存） ----------
    // 聊天密钥是随机数，不是口令本身。它被口令派生的 KEK 包着放在云端，
    // 本机这份用 Keystore 再包一层，省掉每次启动都跑一遍 PBKDF2。

    fun saveChatKey(code: String, key: ByteArray, saltB64: String) {
        val enc = runCatching { KeystoreBox.encrypt(key) }.getOrNull() ?: return
        prefs.edit()
            .putString("chat_key_" + code.uppercase(), android.util.Base64.encodeToString(enc, android.util.Base64.NO_WRAP))
            .putString("chat_salt_" + code.uppercase(), saltB64)
            .apply()
    }

    fun loadChatKey(code: String): Pair<ByteArray, String>? {
        val raw = prefs.getString("chat_key_" + code.uppercase(), null) ?: return null
        val salt = prefs.getString("chat_salt_" + code.uppercase(), "") ?: return null
        val key = runCatching {
            KeystoreBox.decrypt(android.util.Base64.decode(raw, android.util.Base64.NO_WRAP))
        }.getOrNull() ?: return null
        return key to salt
    }

    fun clearChatKey(code: String) {
        prefs.edit()
            .remove("chat_key_" + code.uppercase())
            .remove("chat_salt_" + code.uppercase())
            .apply()
    }

    // ---------- 聊天：本机留全量 ----------
    // 云端只保留最近 400 条，本机这份才是完整历史，也是备份包的内容来源。

    private fun chatFile(code: String): File =
        File(File(ctx.filesDir, "chat").apply { mkdirs() }, code.uppercase() + ".json")

    fun saveChat(code: String, list: List<ChatMessage>) {
        runCatching {
            chatFile(code).writeText(JSONArray().apply { list.forEach { put(it.toJson()) } }.toString())
        }
    }

    fun loadChat(code: String): List<ChatMessage> = runCatching {
        val f = chatFile(code)
        if (!f.exists()) return@runCatching emptyList()
        val arr = JSONArray(f.readText())
        (0 until arr.length()).map {
            val m = ChatMessage.from(arr.getJSONObject(it))
            // 上次进程没等发完就退出了：重启后当失败处理，点一下可重发
            if (m.state == "SENDING") m.copy(state = "FAILED") else m
        }
    }.getOrDefault(emptyList())

    // ---------- 口令：Keystore 加密后存 prefs ----------
    // 不存明文。Keystore 里的密钥不可导出，设备被 root 才可能被取走。

    fun savePass(code: String, pass: String) {
        val key = "pass_" + code.uppercase()
        if (pass.isBlank()) {
            prefs.edit().remove(key).apply()
            return
        }
        val enc = runCatching { KeystoreBox.encrypt(pass.toByteArray(Charsets.UTF_8)) }.getOrNull() ?: return
        prefs.edit().putString(key, android.util.Base64.encodeToString(enc, android.util.Base64.NO_WRAP)).apply()
    }

    fun loadPass(code: String): String {
        val key = "pass_" + code.uppercase()
        val raw = prefs.getString(key, null) ?: return ""
        return runCatching {
            val bytes = android.util.Base64.decode(raw, android.util.Base64.NO_WRAP)
            String(KeystoreBox.decrypt(bytes) ?: return "", Charsets.UTF_8)
        }.getOrDefault("")
    }

    // ---------- 加密压缩备份包 ----------

    /** 导出：聊天全量 → JSON → deflate 压缩 → AES-256-GCM 加密 → 写出 */
    fun exportVault(code: String, pass: String, out: java.io.OutputStream): Boolean = runCatching {
        val plain = JSONObject()
            .put("code", code.uppercase())
            .put("exportedAt", System.currentTimeMillis())
            .put("chat", JSONArray().apply { loadChat(code).forEach { put(it.toJson()) } })
            .toString().toByteArray(Charsets.UTF_8)
        out.write(Vault.pack(plain, pass))
        out.flush()
        true
    }.getOrDefault(false)

    /** 恢复：解密 → 解压 → 取出消息列表；口令不对时返回 null（GCM 校验失败） */
    fun importVault(pass: String, input: java.io.InputStream): List<ChatMessage>? = runCatching {
        val plain = Vault.unpack(input.readBytes(), pass) ?: return@runCatching null
        val obj = JSONObject(String(plain, Charsets.UTF_8))
        val arr = obj.optJSONArray("chat") ?: JSONArray()
        (0 until arr.length()).map { ChatMessage.from(arr.getJSONObject(it)) }
    }.getOrNull()

    /** 本机备份包体积估算，给「导出」按钮显示个大致大小 */
    fun vaultBytes(code: String, pass: String): Long = runCatching {
        val plain = JSONObject()
            .put("code", code.uppercase())
            .put("exportedAt", System.currentTimeMillis())
            .put("chat", JSONArray().apply { loadChat(code).forEach { put(it.toJson()) } })
            .toString().toByteArray(Charsets.UTF_8)
        Vault.pack(plain, pass).size.toLong()
    }.getOrDefault(0L)

    companion object {
        /** 分数机制改版号：变了就清一次小游戏榜单与个人纪录 */
        private const val ARCADE_RULE_VERSION = 3
        /** 不是编译期常量（来自 BuildConfig），所以用 val 而不是 const val */
        val DEFAULT_SERVER: String get() = CloudClient.DEFAULT_SERVER
    }
}

/**
 * Android Keystore 里的一把 AES-256-GCM 密钥，用来加密本机要存的口令。
 * 密钥本身不可导出，只有本应用能调它解密。
 */
private object KeystoreBox {
    private const val ALIAS = "sfp_local_key"

    private fun keyStore() = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun secretKey(): javax.crypto.SecretKey {
        val ks = keyStore()
        (ks.getEntry(ALIAS, null) as? java.security.KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = javax.crypto.KeyGenerator.getInstance(
            android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        )
        gen.init(
            android.security.keystore.KeyGenParameterSpec.Builder(
                ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                    android.security.keystore.KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    /** 输出格式：1 字节 IV 长度 + IV + 密文（GCM 的 tag 附在密文尾部） */
    fun encrypt(plain: ByteArray): ByteArray? = runCatching {
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain)
        ByteArray(1 + iv.size + ct.size).also {
            it[0] = iv.size.toByte()
            iv.copyInto(it, 1)
            ct.copyInto(it, 1 + iv.size)
        }
    }.getOrNull()

    fun decrypt(data: ByteArray): ByteArray? = runCatching {
        if (data.size < 14) return@runCatching null
        val ivLen = data[0].toInt()
        if (ivLen <= 0 || data.size < 1 + ivLen + 16) return@runCatching null
        val iv = data.copyOfRange(1, 1 + ivLen)
        val ct = data.copyOfRange(1 + ivLen, data.size)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, secretKey(), javax.crypto.spec.GCMParameterSpec(128, iv))
        cipher.doFinal(ct)
    }.getOrNull()
}

/**
 * 备份包：先 deflate 压缩，再 AES-256-GCM 加密。
 * 密钥从口令派生（PBKDF2），所以两台手机只要口令一致就能互相恢复，不用传密钥。
 * 文件布局：SFPV1 | 版本 | salt | IV | 密文。
 */
object Vault {
    private val MAGIC = byteArrayOf('S'.code.toByte(), 'F'.code.toByte(), 'P'.code.toByte(),
        'V'.code.toByte(), '1'.code.toByte())
    private const val ITER = 120_000
    private const val SALT_LEN = 16
    private const val IV_LEN = 12

    /**
     * 中文口令必须先做 NFKC 归一化：不同输入法会给出全角/半角、带零宽字符的形近字，
     * 不归一两台手机算出来的密钥就不一样，备份会解不开。
     */
    private fun normalize(pass: String): String =
        java.text.Normalizer.normalize(pass, java.text.Normalizer.Form.NFKC)

    private fun deriveKey(pass: String, salt: ByteArray): javax.crypto.spec.SecretKeySpec {
        // PBKDF2WithHmacSHA256 在 API 26 才有；minSdk 24 要留一条 SHA1 的退路
        val alg = runCatching { javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256") }
            .map { "PBKDF2WithHmacSHA256" }
            .getOrDefault("PBKDF2WithHmacSHA1")
        val f = javax.crypto.SecretKeyFactory.getInstance(alg)
        val spec = javax.crypto.spec.PBEKeySpec(normalize(pass).toCharArray(), salt, ITER, 256)
        return javax.crypto.spec.SecretKeySpec(f.generateSecret(spec).encoded, "AES")
    }

    private fun deflate(data: ByteArray): ByteArray {
        val d = java.util.zip.Deflater(6, true)
        d.setInput(data)
        d.finish()
        val out = ByteArrayOutputStream()
        val tmp = ByteArray(8192)
        while (!d.finished()) {
            val n = d.deflate(tmp)
            if (n > 0) out.write(tmp, 0, n)
        }
        d.end()
        return out.toByteArray()
    }

    private fun inflate(data: ByteArray): ByteArray {
        val inf = java.util.zip.Inflater(true)
        inf.setInput(data)
        val out = ByteArrayOutputStream()
        val tmp = ByteArray(8192)
        while (!inf.finished()) {
            val n = runCatching { inf.inflate(tmp) }.getOrDefault(0)
            if (n == 0) break
            out.write(tmp, 0, n)
        }
        inf.end()
        return out.toByteArray()
    }

    fun pack(plain: ByteArray, pass: String): ByteArray {
        val salt = ByteArray(SALT_LEN).also { java.security.SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { java.security.SecureRandom().nextBytes(it) }
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.ENCRYPT_MODE, deriveKey(pass, salt),
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
        val ct = cipher.doFinal(deflate(plain))
        val out = ByteArrayOutputStream()
        out.write(MAGIC)
        out.write(1)          // 版本
        out.write(salt.size); out.write(salt)
        out.write(iv.size); out.write(iv)
        out.write(ct)
        return out.toByteArray()
    }

    /** 口令错或者文件被改过，GCM 校验会失败，这里返回 null */
    fun unpack(data: ByteArray, pass: String): ByteArray? = runCatching {
        if (data.size < 5 + 1 + 1 + SALT_LEN + 1 + IV_LEN + 16) return@runCatching null
        val magic = data.copyOfRange(0, 5)
        if (!magic.contentEquals(MAGIC)) return@runCatching null
        var p = 5
        p += 1 // 版本
        val saltLen = data[p].toInt(); p += 1
        val salt = data.copyOfRange(p, p + saltLen); p += saltLen
        val ivLen = data[p].toInt(); p += 1
        val iv = data.copyOfRange(p, p + ivLen); p += ivLen
        val ct = data.copyOfRange(p, data.size)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.DECRYPT_MODE, deriveKey(pass, salt),
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
        inflate(cipher.doFinal(ct))
    }.getOrNull()
}
