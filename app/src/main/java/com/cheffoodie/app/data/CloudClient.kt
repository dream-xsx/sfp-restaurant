package com.cheffoodie.app.data

import android.net.Uri
import com.cheffoodie.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 云端厨房客户端：HttpURLConnection + org.json，零第三方依赖。
 * 服务端是唯一真相，客户端只做乐观更新，随后由轮询校正。
 *
 * 每个请求都带口令指纹（X-Pass-Key），服务端据此放行数据与写入。
 * 指纹是一次 sha256 的内存比对，不碰 scrypt —— 2 秒轮询也不会压 CPU。
 */
class CloudClient(server: String, private val passKeyProvider: () -> String = { "" }) {

    private val host: String
    private val share: String?

    init {
        val trimmed = server.trim()
        val u = runCatching { Uri.parse(trimmed) }.getOrNull()
        val h = u?.host
        val scheme = u?.scheme ?: "https"
        val port = u?.port ?: -1
        host = when {
            h.isNullOrBlank() -> trimmed.trimEnd('/')
            port > 0 -> "$scheme://$h:$port"
            else -> "$scheme://$h"
        }
        share = u?.getQueryParameter("sharecode")
    }

    private fun url(path: String, query: Map<String, String> = emptyMap()): String {
        val sb = StringBuilder(host).append(path)
        val params = mutableListOf<String>()
        if (share != null) params += "sharecode=${URLEncoder.encode(share, "UTF-8")}"
        query.forEach { (k, v) -> params += "$k=${URLEncoder.encode(v, "UTF-8")}" }
        if (params.isNotEmpty()) sb.append("?").append(params.joinToString("&"))
        return sb.toString()
    }

    /** 口令相关的返回：成功时带房间码，失败时带服务端给的提示 */
    data class PassResult(
        val ok: Boolean,
        val code: String = "",
        val chefName: String = "",
        val hasPass: Boolean = false,
        val error: String = ""
    )

    /**
     * 请求并把状态码一起带回来。
     * call() 只看成败，但「口令被占用」「找不到厨房」这些得让用户看见，
     * 所以另留一条路把 body 和 code 都读出来。
     */
    private suspend fun callDetailed(
        path: String,
        method: String,
        body: JSONObject?,
        query: Map<String, String> = emptyMap(),
        readTimeoutMs: Int = 8000
    ): Pair<Int, JSONObject?> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url(path, query)).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 8000
                readTimeout = readTimeoutMs
                setRequestProperty("Accept", "application/json")
                val pk = passKeyProvider()
                if (pk.isNotEmpty()) setRequestProperty("X-Pass-Key", pk)
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (body != null) {
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText()
            } ?: ""
            val json = runCatching { JSONObject(text) }.getOrNull()
            code to json
        } catch (e: Exception) {
            0 to null
        } finally {
            conn?.disconnect()
        }
    }

    private suspend fun call(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        query: Map<String, String> = emptyMap(),
        readTimeoutMs: Int = 8000
    ): JSONObject? {
        val (code, json) = callDetailed(path, method, body, query, readTimeoutMs)
        return if (code in 200..299) json else null
    }

    /** 开一间新房：口令即门牌，服务端据此建索引 */
    suspend fun createKitchen(chefName: String, pass: String): PassResult {
        val (code, json) = callDetailed(
            "/api/kitchen", "POST",
            JSONObject().put("chefName", chefName).put("pass", pass)
        )
        if (code !in 200..299 || json == null) {
            return PassResult(false, error = json?.optString("message").orEmpty())
        }
        val k = json.optJSONObject("kitchen")
        return PassResult(
            ok = true,
            code = json.optString("code"),
            chefName = k?.optString("chefName").orEmpty(),
            hasPass = json.optBoolean("hasPass", true)
        )
    }

    /** 用一句口令找厨房 —— 找到就等于钥匙对了 */
    suspend fun openByPass(pass: String): PassResult {
        val (code, json) = callDetailed(
            "/api/kitchen/open", "POST",
            JSONObject().put("pass", pass)
        )
        if (code !in 200..299 || json == null) {
            return PassResult(false, error = json?.optString("message").orEmpty())
        }
        val k = json.optJSONObject("kitchen")
        return PassResult(
            ok = true,
            code = json.optString("code"),
            chefName = k?.optString("chefName").orEmpty(),
            hasPass = json.optBoolean("hasPass", true)
        )
    }

    /** 设置或修改口令；已设过时必须给 oldPass。失败要能告诉用户是被占用了还是原口令不对 */
    suspend fun setPassDetailed(code: String, pass: String, oldPass: String = ""): PassResult {
        val (st, json) = callDetailed(
            "/api/kitchen/$code/pass", "POST",
            JSONObject().put("pass", pass).put("oldPass", oldPass)
        )
        return if (st in 200..299) PassResult(true)
        else PassResult(false, error = json?.optString("message").orEmpty())
    }

    suspend fun pull(code: String, since: Long): KitchenState? = pullDetailed(code, since).second

    /**
     * 带状态码的拉取。
     * 轮询要区分「网络暂时不通」和「这间厨房在云端真的没了」：
     * 前者等一会儿就好，后者得让人知道并重新开一间，不能一直显示本机缓存装作没事。
     */
    suspend fun pullDetailed(code: String, since: Long): Pair<Int, KitchenState?> {
        val (status, res) = callDetailed(
            "/api/kitchen/$code", "GET", null, mapOf("since" to since.toString())
        )
        if (status !in 200..299 || res == null || !res.optBoolean("ok")) return status to null
        return status to parseState(res)
    }

    private fun parseState(res: JSONObject): KitchenState {
        val dishesArr = res.optJSONArray("dishes") ?: JSONArray()
        val ordersArr = res.optJSONArray("orders") ?: JSONArray()
        val eventsArr = res.optJSONArray("events") ?: JSONArray()
        val cookObj = res.optJSONObject("cook")
        val cook = if (cookObj == null) emptyMap() else buildMap {
            cookObj.keys().forEach { id ->
                cookObj.optJSONObject(id)?.let { put(id, CookState.from(it)) }
            }
        }
        val kJson = res.getJSONObject("kitchen")
        // 老服务端不回 hasPass；只有它明确说了，才允许覆盖本机记住的状态
        val hasPassOverride = when {
            kJson.has("hasPass") -> kJson.optBoolean("hasPass", false)
            res.has("hasPass") -> res.optBoolean("hasPass", false)
            else -> null
        }
        return KitchenState(
            kitchen = Kitchen.from(kJson),
            hasPassOverride = hasPassOverride,
            dishes = (0 until dishesArr.length()).map { Dish.from(dishesArr.getJSONObject(it)) },
            orders = (0 until ordersArr.length()).map { Order.from(ordersArr.getJSONObject(it)) },
            pantry = Pantry.from(res.optJSONObject("pantry")),
            arcade = ArcadeScore.listFrom(res.optJSONObject("arcade")),
            assist = AssistReq.from(res.optJSONObject("help")),
            chatSeq = res.optLong("chatSeq"),
            cook = cook,
            rev = res.optLong("rev"),
            events = (0 until eventsArr.length()).map { AppEvent.from(eventsArr.getJSONObject(it)) }
        )
    }

    /**
     * 增量拉聊天。after 传本机已有的最大 seq。
     * waitSec > 0 时走服务端长轮询：没新消息服务端先挂着，新消息一到立刻返回，最迟 waitSec 秒回空。
     */
    suspend fun fetchChat(code: String, after: Long, limit: Int = 100, waitSec: Int = 0): Pair<Long, List<ChatMessage>>? {
        val q = mutableMapOf("after" to after.toString(), "limit" to limit.toString())
        if (waitSec > 0) q["wait"] = waitSec.toString()
        val res = call(
            "/api/kitchen/$code/chat",
            query = q,
            readTimeoutMs = if (waitSec > 0) waitSec * 1000 + 8000 else 8000
        ) ?: return null
        if (!res.optBoolean("ok")) return null
        val arr = res.optJSONArray("items") ?: JSONArray()
        val list = (0 until arr.length()).map { ChatMessage.from(arr.getJSONObject(it)) }
        return res.optLong("seq") to list
    }

    suspend fun sendChat(code: String, msg: ChatMessage): ChatMessage? {
        val res = call("/api/kitchen/$code/chat", "POST", JSONObject().put("msg", msg.toWireJson()))
            ?: return null
        if (!res.optBoolean("ok")) return null
        return res.optJSONObject("msg")?.let { ChatMessage.from(it) }
    }

    /** 云端这张图的完整地址。库里只存相对路径，换服务器/换域名都不会把老图弄丢 */
    fun photoUrl(path: String): String =
        if (path.startsWith("http") || path.startsWith("/data/")) path else url(path)

    /** 上传聊天图片（已是密文），返回相对路径 */
    suspend fun uploadChatPhoto(code: String, base64: String): String? {
        val res = call("/api/kitchen/$code/chat/photo", "POST", JSONObject().put("data", base64))
            ?: return null
        if (!res.optBoolean("ok")) return null
        val p = res.optString("path")
        if (p.isBlank()) return null
        return p
    }

    /** 聊天密钥的公开参数：盐 + 被口令包住的密钥。两者都不怕被人看到 */
    data class ChatKeyMeta(val salt: String = "", val wrap: String = "")

    suspend fun fetchChatKey(code: String): ChatKeyMeta? {
        val res = call("/api/kitchen/$code/chat-key") ?: return null
        if (!res.optBoolean("ok")) return null
        return ChatKeyMeta(res.optString("salt"), res.optString("wrap"))
    }

    suspend fun pushChatKey(code: String, salt: String, wrap: String): Boolean =
        call("/api/kitchen/$code/chat-key", "POST", JSONObject().put("salt", salt).put("wrap", wrap))
            ?.optBoolean("ok") == true

    suspend fun fetchUsage(code: String): Usage? {
        val res = call("/api/kitchen/$code/usage") ?: return null
        return if (res.optBoolean("ok")) Usage.from(res) else null
    }

    suspend fun pushCookStep(
        code: String, orderId: String, stage: String, step: String, combo: Int, heat: Int
    ): Boolean = call(
        "/api/kitchen/$code/cook/$orderId/step", "POST",
        JSONObject().put("stage", stage).put("step", step).put("combo", combo).put("heat", heat)
    )?.optBoolean("ok") == true

    suspend fun finishCook(
        code: String, orderId: String, score: Int, grade: String, combo: Int, heat: Int, dishName: String
    ): Boolean = call(
        "/api/kitchen/$code/cook/$orderId/finish", "POST",
        JSONObject().put("score", score).put("grade", grade)
            .put("combo", combo).put("heat", heat).put("dishName", dishName)
    )?.optBoolean("ok") == true

    suspend fun pushDish(code: String, dish: Dish): Boolean =
        call("/api/kitchen/$code/dish", "POST", JSONObject().put("dish", dish.toJson()))
            ?.optBoolean("ok") == true

    suspend fun deleteDish(code: String, dishId: String): Boolean =
        call("/api/kitchen/$code/dish/$dishId/delete", "POST", JSONObject())
            ?.optBoolean("ok") == true

    suspend fun pushOrder(code: String, order: Order): Boolean =
        call("/api/kitchen/$code/order", "POST", JSONObject().put("order", order.toJson()))
            ?.optBoolean("ok") == true

    suspend fun orderAction(code: String, orderId: String, action: String, reason: String = ""): Boolean =
        call(
            "/api/kitchen/$code/order/$orderId/$action", "POST",
            JSONObject().put("reason", reason)
        )?.optBoolean("ok") == true

    suspend fun pushPantry(code: String, pantry: Pantry): Boolean =
        call("/api/kitchen/$code/pantry", "POST", JSONObject().put("pantry", pantry.toJson()))
            ?.optBoolean("ok") == true

    /** 上报小游戏成绩：服务端只往高了存，返回最新榜单 */
    suspend fun pushArcade(code: String, game: String, name: String, score: Int, level: Int): Boolean =
        call(
            "/api/kitchen/$code/arcade", "POST",
            JSONObject().put("game", game).put("name", name)
                .put("score", score).put("level", level)
        )?.optBoolean("ok") == true

    /**
     * 小游戏求助：发起方喊一声，对方在任意页面看到后点头/摇头。
     * 一条答应下来就够复活一次，所以同时只挂一条。
     */
    suspend fun askAssist(code: String, from: String, game: String, level: Int): AssistReq? {
        val (st, json) = callDetailed(
            "/api/kitchen/$code/help", "POST",
            JSONObject().put("from", from).put("game", game).put("level", level)
        )
        // 409 = 已经有别人挂着一条在等，把那条带回来，让界面显示「对方正等着」而不是报错
        return AssistReq.from(json?.optJSONObject("help"))
    }

    suspend fun answerAssist(code: String, by: String, accept: Boolean): AssistReq? {
        val res = call(
            "/api/kitchen/$code/help/answer", "POST",
            JSONObject().put("by", by).put("accept", accept)
        ) ?: return null
        return AssistReq.from(res.optJSONObject("help"))
    }

    suspend fun clearAssist(code: String): Boolean =
        call("/api/kitchen/$code/help/clear", "POST", JSONObject())?.optBoolean("ok") == true

    suspend fun pingPantry(code: String, by: String, note: String): Boolean =
        call(
            "/api/kitchen/$code/pantry/ping", "POST",
            JSONObject().put("by", by).put("note", note)
        )?.optBoolean("ok") == true

    /**
     * 开发模式的整包同步：本机的菜单、食材、厨房状态一次覆盖到云端。
     * 逐条推会把 rev 刷成几十次，对端横幅会连环炸，这里走一个接口解决。
     */
    suspend fun syncAll(code: String, kitchen: Kitchen, dishes: List<Dish>, pantry: Pantry): Boolean {
        val body = JSONObject()
            .put("kitchen", kitchen.toJson())
            .put("dishes", JSONArray().apply { dishes.forEach { put(it.toJson()) } })
            .put("pantry", pantry.toJson())
        return call("/api/kitchen/$code/sync", "POST", body)?.optBoolean("ok") == true
    }

    /** 开发模式下删一条订单 */
    suspend fun deleteOrder(code: String, orderId: String): Boolean =
        call("/api/kitchen/$code/order/$orderId/delete", "POST", JSONObject())
            ?.optBoolean("ok") == true

    suspend fun setKitchen(code: String, isOpen: Boolean, chefName: String): Boolean =
        call(
            "/api/kitchen/$code/open", "POST",
            JSONObject().put("isOpen", isOpen).put("chefName", chefName)
        )?.optBoolean("ok") == true

    /** 上传压缩后的菜品照片，返回可公网访问的图片地址 */
    suspend fun uploadPhoto(code: String, base64: String): String? {
        val res = call("/api/kitchen/$code/photo", "POST", JSONObject().put("data", base64)) ?: return null
        if (!res.optBoolean("ok")) return null
        val p = res.optString("path")
        if (p.isBlank()) return null
        // 托管网关对所有路径都校验分享码，图片地址也必须带上
        return url(p)
    }

    suspend fun reviewOrder(code: String, orderId: String, stars: Int, text: String): Boolean =
        call(
            "/api/kitchen/$code/order/$orderId/review", "POST",
            JSONObject().put("stars", stars).put("text", text)
        )?.optBoolean("ok") == true

    companion object {
        /**
         * 口令指纹：sha256(NFKC(trim(口令))) 的前 32 位十六进制。
         * 必须和服务端 passKey() 逐位一致 —— 少一位、差一个归一化，就会出现
         * 「app 里能进、接口全 401」这种最难查的错。
         */
        fun fingerprint(pass: String): String {
            val p = java.text.Normalizer.normalize(pass.trim(), java.text.Normalizer.Form.NFKC)
            if (p.isEmpty()) return ""
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(p.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(64)
            digest.forEach { b ->
                val v = b.toInt() and 0xFF
                if (v < 16) sb.append('0')
                sb.append(Integer.toHexString(v))
            }
            return sb.substring(0, 32)
        }

        /**
         * 默认云端厨房地址由构建注入（local.properties 的 cloud.server）。
         * 地址里带的是自己的部署分享码，属于私有配置，开源仓库里不写死。
         * 留空时安装后到「我的 → 云端厨房地址」里手填自己部署的实例。
         */
        val DEFAULT_SERVER: String = BuildConfig.DEFAULT_SERVER
    }
}
