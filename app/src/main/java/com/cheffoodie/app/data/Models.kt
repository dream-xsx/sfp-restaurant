package com.cheffoodie.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class Role { NONE, CHEF, FOODIE }

/**
 * 表情包图片复用「图片消息」通道（kind=image + 加密照片），旧服务端和旧客户端都能照常收发。
 * 正文用这个前缀标记「这是表情包不是普通照片」，聊天里不套气泡、直接显示成一张贴纸。
 */
const val STICKER_IMG_PREFIX = "[表情包]"

enum class OrderStatus(val label: String) {
    PENDING("待接单"),
    ACCEPTED("制作中"),
    DONE("已完成"),
    REJECTED("已拒绝")
}

data class Dish(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val price: Double,
    val category: String,
    val desc: String = "",
    val minutes: Int = 15,
    val art: Int = 0,
    val photo: String? = null,
    val available: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("price", price)
        put("category", category); put("desc", desc); put("minutes", minutes)
        put("art", art); put("photo", photo ?: JSONObject.NULL); put("available", available)
    }

    companion object {
        fun from(o: JSONObject) = Dish(
            id = o.optString("id"),
            name = o.optString("name"),
            price = o.optDouble("price", 0.0),
            category = o.optString("category"),
            desc = o.optString("desc"),
            minutes = o.optInt("minutes", 15),
            art = o.optInt("art", 0),
            photo = if (o.isNull("photo")) null else o.optString("photo"),
            available = o.optBoolean("available", true)
        )
    }
}

/** 购物车一行：菜品 + 数量 + 这一份的单独备注 */
data class CartLine(
    val dish: Dish,
    val qty: Int,
    val note: String = ""
)

/** 订单里的一项。note 是吃货对这一份菜的单独要求，custom 标记为菜单外的自定义菜 */
data class OrderItem(
    val dishId: String,
    val name: String,
    val price: Double,
    val qty: Int,
    val note: String = "",
    val custom: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("dishId", dishId); put("name", name); put("price", price); put("qty", qty)
        put("note", note); put("custom", custom)
    }

    companion object {
        fun from(o: JSONObject) = OrderItem(
            dishId = o.optString("dishId"),
            name = o.optString("name"),
            price = o.optDouble("price"),
            qty = o.optInt("qty", 1),
            note = o.optString("note"),
            custom = o.optBoolean("custom", false)
        )
    }
}

data class Order(
    val id: String = UUID.randomUUID().toString().take(8),
    val items: List<OrderItem>,
    val note: String = "",
    val total: Double,
    val status: OrderStatus = OrderStatus.PENDING,
    val rejectReason: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val fromName: String = "吃货",
    val handledAt: Long? = null,
    val stars: Int = 0,
    val reviewText: String = "",
    val reviewedAt: Long? = null
) {
    val count: Int get() = items.sumOf { it.qty }
    val reviewed: Boolean get() = reviewedAt != null

    /** 订单里所有带备注的条目，方便厨师一眼看到要求 */
    val itemNotes: List<OrderItem> get() = items.filter { it.note.isNotBlank() }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("items", JSONArray().apply { items.forEach { put(it.toJson()) } })
        put("note", note); put("total", total); put("status", status.name)
        put("rejectReason", rejectReason ?: JSONObject.NULL)
        put("createdAt", createdAt); put("fromName", fromName)
        put("handledAt", handledAt ?: JSONObject.NULL)
        put("stars", stars); put("reviewText", reviewText)
        put("reviewedAt", reviewedAt ?: JSONObject.NULL)
    }

    companion object {
        fun from(o: JSONObject): Order {
            val arr = o.optJSONArray("items") ?: JSONArray()
            val list = (0 until arr.length()).map { OrderItem.from(arr.getJSONObject(it)) }
            return Order(
                id = o.optString("id"),
                items = list,
                note = o.optString("note"),
                total = o.optDouble("total"),
                status = runCatching { OrderStatus.valueOf(o.optString("status")) }.getOrDefault(OrderStatus.PENDING),
                rejectReason = if (o.isNull("rejectReason")) null else o.optString("rejectReason"),
                createdAt = o.optLong("createdAt"),
                fromName = o.optString("fromName", "吃货"),
                handledAt = if (o.isNull("handledAt")) null else o.optLong("handledAt"),
                stars = o.optInt("stars", 0),
                reviewText = o.optString("reviewText"),
                reviewedAt = if (o.isNull("reviewedAt")) null else o.optLong("reviewedAt")
            )
        }
    }
}

data class Kitchen(
    val code: String = "",
    val chefName: String = "厨神",
    val isOpen: Boolean = true,
    /** 这间厨房是否设了口令（服务端只回布尔，不回哈希） */
    val hasPass: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("code", code); put("chefName", chefName); put("isOpen", isOpen)
        put("hasPass", hasPass)
    }

    companion object {
        fun from(o: JSONObject) = Kitchen(
            o.optString("code"), o.optString("chefName", "厨神"), o.optBoolean("isOpen", true),
            o.optBoolean("hasPass", false)
        )
    }
}

/** 后端下发的增量事件，用于播放提示音与顶部横幅 */
data class AppEvent(val type: String, val orderId: String?, val at: Long) {
    companion object {
        const val NEW_ORDER = "new_order"
        const val ACCEPTED = "accepted"
        const val REJECTED = "rejected"
        const val DONE = "done"
        const val REVIEWED = "reviewed"
        const val PANTRY_CHANGED = "pantry_changed"
        const val PANTRY_PING = "pantry_ping"
        const val ORDER_DELETED = "order_deleted"
        const val COOK_STEP = "cook_step"
        const val COOK_DONE = "cook_done"
        const val PASS_CHANGED = "pass_changed"

        fun from(o: JSONObject) = AppEvent(
            o.optString("type"), if (o.isNull("orderId")) null else o.optString("orderId"), o.optLong("at")
        )
    }
}

/** 食材库存状态：厨师一眼看出哪些该补了 */
enum class Stock(val label: String) {
    ENOUGH("充足"),
    LOW("不多了"),
    OUT("没了")
}

data class Ingredient(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val note: String = "",
    val stock: Stock = Stock.ENOUGH,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("note", note)
        put("stock", stock.name); put("updatedAt", updatedAt)
    }

    companion object {
        fun from(o: JSONObject) = Ingredient(
            id = o.optString("id"),
            name = o.optString("name"),
            note = o.optString("note"),
            stock = runCatching { Stock.valueOf(o.optString("stock")) }.getOrDefault(Stock.ENOUGH),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
        )
    }
}

/** 吃货催更的那一下：谁催的、什么时候、留了什么话 */
data class PantryPing(
    val at: Long = 0L,
    val by: String = "",
    val note: String = ""
) {
    val active: Boolean get() = at > 0

    fun toJson(): JSONObject = JSONObject().apply {
        put("at", at); put("by", by); put("note", note)
    }

    companion object {
        fun from(o: JSONObject?) = PantryPing(
            at = o?.optLong("at", 0L) ?: 0L,
            by = o?.optString("by").orEmpty(),
            note = o?.optString("note").orEmpty()
        )
    }
}

/** 当前食材清单。updatedAt 是整张清单最后一次被厨师改动的时间 */
data class Pantry(
    val items: List<Ingredient> = emptyList(),
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
    val ping: PantryPing? = null
) {
    val lowCount: Int get() = items.count { it.stock != Stock.ENOUGH }

    fun toJson(): JSONObject = JSONObject().apply {
        put("items", JSONArray().apply { items.forEach { put(it.toJson()) } })
        put("updatedAt", updatedAt)
        put("updatedBy", updatedBy)
        put("ping", ping?.toJson() ?: JSONObject.NULL)
    }

    companion object {
        fun from(o: JSONObject?): Pantry {
            if (o == null) return Pantry()
            val arr = o.optJSONArray("items") ?: JSONArray()
            return Pantry(
                items = (0 until arr.length()).map { Ingredient.from(arr.getJSONObject(it)) },
                updatedAt = o.optLong("updatedAt", 0L),
                updatedBy = o.optString("updatedBy"),
                ping = if (o.isNull("ping")) null else PantryPing.from(o.optJSONObject("ping"))
            )
        }
    }
}

/** 厨房里一个人在某款小游戏上的最好成绩 */
data class ArcadeScore(
    val name: String = "",
    val score: Int = 0,
    val level: Int = 0,
    val at: Long = 0
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("score", score)
        .put("level", level)
        .put("at", at)

    companion object {
        fun listFrom(o: JSONObject?): Map<String, List<ArcadeScore>> {
            if (o == null) return emptyMap()
            val out = LinkedHashMap<String, List<ArcadeScore>>()
            val keys = o.keys()
            while (keys.hasNext()) {
                val game = keys.next()
                val arr = o.optJSONArray(game) ?: continue
                val list = ArrayList<ArcadeScore>(arr.length())
                for (i in 0 until arr.length()) {
                    val e = arr.optJSONObject(i) ?: continue
                    list.add(
                        ArcadeScore(
                            name = e.optString("name"),
                            score = e.optInt("score"),
                            level = e.optInt("level"),
                            at = e.optLong("at")
                        )
                    )
                }
                out[game] = list
            }
            return out
        }
    }
}

/**
 * 小游戏里的求助条：一方在某款游戏里卡住了，请厨房里另一个人点头，
 * 点头之后发起方这一局可以原地复活一次。
 *
 * 一间厨房同时只挂一条，status: wait / ok / no。发起方用掉后主动清场，
 * 没人理 90 秒服务端也会作废，不会一直挂在对方的屏幕上。
 */
data class AssistReq(
    val from: String = "",
    val game: String = "",
    val level: Int = 0,
    val at: Long = 0,
    val status: String = "wait",
    val by: String = "",
    val answeredAt: Long = 0
) {
    val waiting: Boolean get() = status == "wait"

    companion object {
        fun from(o: JSONObject?): AssistReq? {
            if (o == null || o.isNull("from")) return null
            val from = o.optString("from")
            if (from.isBlank()) return null
            return AssistReq(
                from = from,
                game = o.optString("game"),
                level = o.optInt("level"),
                at = o.optLong("at"),
                status = o.optString("status", "wait"),
                by = o.optString("by"),
                answeredAt = o.optLong("answeredAt")
            )
        }
    }
}

data class KitchenState(
    val kitchen: Kitchen = Kitchen(),
    val dishes: List<Dish> = emptyList(),
    val orders: List<Order> = emptyList(),
    val pantry: Pantry = Pantry(),
    /** 小游戏成绩：游戏 id → 榜上每人的最好成绩 */
    val arcade: Map<String, List<ArcadeScore>> = emptyMap(),
    /** 厨房里挂着的求助条：有人在某款小游戏卡住了，等对方点头 */
    val assist: AssistReq? = null,
    /** 聊天只回序号，内容走独立接口——避免 2 秒轮询反复刷聊天记录 */
    val chatSeq: Long = 0,
    val cook: Map<String, CookState> = emptyMap(),
    val rev: Long = 0,
    val events: List<AppEvent> = emptyList(),
    /**
     * 服务端有没有明确回答「这间房上没上锁」。
     * null = 服务端没说（老版本、或字段缺失），此时不能拿它覆盖本机已有的记忆，
     * 否则每 2 秒一次的轮询会把「已设口令」冲成「没设」。
     */
    val hasPassOverride: Boolean? = null
)

/** 引用回复要带的三样：被引那条的 id、谁说的、说了什么（预览已截断） */
data class ChatReply(
    val id: String = "",
    val from: String = "",
    val preview: String = ""
)

/**
 * 一条聊天消息。seq 由服务端自增，客户端用它做增量拉取的去重键。
 *
 * 隐私口径：**本机存明文，云端只存密文**。
 * 上行时 text / reply 一起打进 [enc]（AES-GCM），服务端与平台方都读不懂；
 * 下行拿到密文后本机解开，落本地文件的是明文，方便搜索和秒开。
 */
data class ChatMessage(
    val seq: Long = 0,
    val id: String = UUID.randomUUID().toString().take(10),
    val from: String = "",
    /** text / image / nudge（拍一拍）/ sticker（表情包） */
    val kind: String = "text",
    val text: String = "",
    /** 相对路径 /api/photos/xxx.jpg —— 不存完整地址，换服务器后老消息也还能显示 */
    val photo: String? = null,
    /** 图片文件本身是否也是密文 */
    val photoEnc: Boolean = false,
    val at: Long = System.currentTimeMillis(),
    /** 引用回复 */
    val reply: ChatReply? = null,
    /** 只在传输中出现：密文。本机存盘时清空 */
    val enc: String = "",
    /** 本机待发送/发送失败的状态：SENDING / FAILED / 空（已落云端） */
    val state: String = ""
) {
    val isImage: Boolean get() = kind == "image"
    val isNudge: Boolean get() = kind == "nudge"
    val isSticker: Boolean get() = kind == "sticker"
    /** 图片通道里的表情包（热门表情包 / DIY 合成的成品） */
    val isStickerImage: Boolean get() = kind == "image" && text.startsWith(STICKER_IMG_PREFIX)
    val stickerLabel: String get() = if (isStickerImage) text.removePrefix(STICKER_IMG_PREFIX).trim() else ""

    /** 本机存盘用：不写 enc，只写解开后的明文 */
    fun toJson(): JSONObject = JSONObject().apply {
        put("seq", seq); put("id", id); put("from", from); put("kind", kind)
        put("text", text); put("photo", photo ?: JSONObject.NULL); put("at", at)
        if (photoEnc) put("photoEnc", true)
        // 失败/发送中要落盘：进程被杀后重启还能点「重试」，别让失败消息变成点不动的僵尸
        if (state.isNotEmpty()) put("state", state)
        reply?.let { r ->
            put("reply", JSONObject().put("id", r.id).put("from", r.from).put("p", r.preview))
        }
    }

    /** 上行用：内容全部换成密文，明文字段一律为空 */
    fun toWireJson(): JSONObject = JSONObject().apply {
        put("id", id); put("from", from); put("kind", kind); put("at", at)
        if (photo != null) { put("photo", photo); put("photoEnc", photoEnc) }
        if (enc.isNotEmpty()) put("enc", enc)
    }

    companion object {
        fun from(o: JSONObject) = ChatMessage(
            seq = o.optLong("seq"),
            id = o.optString("id"),
            from = o.optString("from"),
            kind = o.optString("kind", "text"),
            text = o.optString("text"),
            photo = if (o.isNull("photo")) null else o.optString("photo"),
            photoEnc = o.optBoolean("photoEnc", false),
            at = o.optLong("at"),
            reply = o.optJSONObject("reply")?.let {
                ChatReply(
                    id = it.optString("id"),
                    from = it.optString("from"),
                    preview = it.optString("p")
                )
            },
            enc = o.optString("enc"),
            state = o.optString("state")
        )
    }
}

/** 做菜过程中的一步，观看端只读 */
data class CookStep(val name: String = "", val at: Long = 0L)

/** 一次做菜的实时状态。done 之后服务端不再下发，只在 cookRecords 里留成绩 */
data class CookState(
    val orderId: String = "",
    val stage: String = "PREP",
    val steps: List<CookStep> = emptyList(),
    val combo: Int = 0,
    val heat: Int = 0,
    val done: Boolean = false,
    val updatedAt: Long = 0L
) {
    companion object {
        fun from(o: JSONObject): CookState {
            val arr = o.optJSONArray("steps") ?: JSONArray()
            return CookState(
                orderId = o.optString("orderId"),
                stage = o.optString("stage", "PREP"),
                steps = (0 until arr.length()).map {
                    val s = arr.getJSONObject(it)
                    CookStep(s.optString("name"), s.optLong("at"))
                },
                combo = o.optInt("combo"),
                heat = o.optInt("heat"),
                done = o.optBoolean("done", false),
                updatedAt = o.optLong("updatedAt")
            )
        }
    }
}

/** 开发模式下的额度面板：全是服务端自统计，不是托管平台的真实配额 */
data class Usage(
    val dataBytes: Long = 0,
    val kitchenBytes: Long = 0,
    val photoBytes: Long = 0,
    val photoCount: Int = 0,
    val archiveBytes: Long = 0,
    val chatCount: Int = 0,
    val keptInFile: Int = 0,
    val orderCount: Int = 0,
    val dishCount: Int = 0,
    val requestsToday: Int = 0,
    val uptimeHours: Double = 0.0,
    val estChatYearBytes: Long = 0,
    val note: String = ""
) {
    companion object {
        fun from(o: JSONObject) = Usage(
            dataBytes = o.optLong("dataBytes"),
            kitchenBytes = o.optLong("kitchenBytes"),
            photoBytes = o.optLong("photoBytes"),
            photoCount = o.optInt("photoCount"),
            archiveBytes = o.optLong("archiveBytes"),
            chatCount = o.optInt("chatCount"),
            keptInFile = o.optInt("keptInFile"),
            orderCount = o.optInt("orderCount"),
            dishCount = o.optInt("dishCount"),
            requestsToday = o.optInt("requestsToday"),
            uptimeHours = o.optDouble("uptimeHours", 0.0),
            estChatYearBytes = o.optLong("estChatYearBytes"),
            note = o.optString("note")
        )
    }
}
