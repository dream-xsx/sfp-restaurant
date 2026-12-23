package com.cheffoodie.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cheffoodie.app.data.AppEvent
import com.cheffoodie.app.data.ArcadeScore
import com.cheffoodie.app.data.AssistReq
import com.cheffoodie.app.data.CartLine
import com.cheffoodie.app.data.ChatCrypto
import com.cheffoodie.app.data.ChatMessage
import com.cheffoodie.app.data.ChatReply
import com.cheffoodie.app.data.ChatNotifier
import com.cheffoodie.app.data.ChatWatchService
import com.cheffoodie.app.data.CloudClient
import com.cheffoodie.app.data.CookState
import com.cheffoodie.app.data.Dish
import com.cheffoodie.app.data.DiyTemplate
import com.cheffoodie.app.data.FavSticker
import com.cheffoodie.app.data.HotSticker
import com.cheffoodie.app.data.OnlineHit
import com.cheffoodie.app.data.OnlineStickers
import com.cheffoodie.app.data.Ingredient
import com.cheffoodie.app.data.Kitchen
import com.cheffoodie.app.data.KitchenState
import com.cheffoodie.app.data.LocalStore
import com.cheffoodie.app.data.Order
import com.cheffoodie.app.data.OrderItem
import com.cheffoodie.app.data.OrderStatus
import com.cheffoodie.app.data.Pantry
import com.cheffoodie.app.data.PantryPing
import com.cheffoodie.app.data.Role
import com.cheffoodie.app.data.Stock
import com.cheffoodie.app.data.Sound
import com.cheffoodie.app.data.StickerHub
import com.cheffoodie.app.data.StickerMaker
import com.cheffoodie.app.data.StickerSaver
import com.cheffoodie.app.data.STICKER_IMG_PREFIX
import com.cheffoodie.app.data.Usage
import com.cheffoodie.app.ui.Banner
import com.cheffoodie.app.ui.ArcadeItem
import com.cheffoodie.app.ui.NODE_NAMES
import com.cheffoodie.app.ui.nodesForRevenue
import com.cheffoodie.app.ui.stageRewardSummary
import com.cheffoodie.app.ui.stageRewards
import com.cheffoodie.app.ui.arcadeRevenue
import com.cheffoodie.app.ui.Glyph
import com.cheffoodie.app.ui.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.random.Random

sealed interface Route {
    data object RolePick : Route
    data object Setup : Route
    data object ChefHome : Route
    data object DishList : Route
    data class DishEdit(val dishId: String?) : Route
    data object ChefOrders : Route
    data object Menu : Route
    data class DishDetail(val dishId: String) : Route
    data object Cart : Route
    data object Track : Route
    data object Pantry : Route
    data object Chat : Route
    data class CookGame(val orderId: String) : Route
    /** 小游戏大厅 */
    data object Arcade : Route
    /** 某一款小游戏，id 见 ArcadeGames */
    data class Game(val id: String) : Route
    data object Me : Route
}

/** 菜单价格改版号：变了就按新版价重刷一遍种子菜 */
private const val PRICE_VERSION = 2
/** 菜单内容改版号：这一版给每间厨房补上四川家常菜 */
private const val SICHUAN_VERSION = 3
/** art 索引从这一号起是川菜插画 */
private const val SICHUAN_ART_FROM = 15

class AppViewModel(app: Application) : AndroidViewModel(app) {

    val store = LocalStore(app)

    /** 收藏夹列表（新收藏的在前）。路径可能是 assets，也可能是私有目录文件；须在 init 前声明（init 里会 refresh） */
    var favoriteStickers by mutableStateOf<List<FavSticker>>(emptyList())
        private set

    /** 用户手动隐藏的单张 id / 整类名：网格、搜索、最近使用、收藏都会跳过，可在「已隐藏」里恢复 */
    var hiddenStickerIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var hiddenStickerCats by mutableStateOf<Set<String>>(emptySet())
        private set

    var role by mutableStateOf(store.role)
        private set
    var kitchen by mutableStateOf(store.loadKitchen() ?: Kitchen())
        private set
    var dishes by mutableStateOf(store.loadDishes())
        private set
    var orders by mutableStateOf(store.loadOrders().sortedByDescending { it.createdAt })
        private set
    /** 今天的食材：厨师维护，吃货围观并催更 */
    var pantry by mutableStateOf(store.loadPantry() ?: Pantry())
        private set
    var cart by mutableStateOf<List<CartLine>>(emptyList())
        private set
    var banner by mutableStateOf<Banner?>(null)
        private set
    var nick by mutableStateOf(store.nickName)
        private set
    var soundOn by mutableStateOf(store.soundOn)
        private set
    /** 哐哐吃吃相样式（0 原味 / 1 鼓腮 / 2 小口 / 3 圆润大嘴），按本机保存 */
    var catchMouth by mutableStateOf(store.catchMouth)
        private set
    var serverUrl by mutableStateOf(store.serverUrl)
        private set
    var connected by mutableStateOf(false)
        private set

    /** 开发模式：打开后才出现实验性设置（如把菜品照片传到云端） */
    var devMode by mutableStateOf(store.devMode)
        private set
    var cloudPhotos by mutableStateOf(store.cloudPhotos)
        private set

    /**
     * 开发模式下的暂存改动：改菜、改食材都只落本机，等用户点「同步」再整包推上去。
     * 调菜单的时候一次改十来个价，逐条推会把云端刷得满屏 rev，对端横幅也会炸。
     */
    var dirtyDishes by mutableStateOf<Set<String>>(emptySet())
        private set
    var dirtyPantry by mutableStateOf(false)
        private set
    var syncing by mutableStateOf(false)
        private set

    /** 还有多少处改动没上云（开发模式下才有意义） */
    val pendingSync: Int
        get() = dirtyDishes.size + if (dirtyPantry) 1 else 0

    // —— 聊天 ——
    /** 本机全量历史。云端只留最近 400 条，这里才是完整的那份，也是备份包的内容 */
    var chat by mutableStateOf<List<ChatMessage>>(emptyList())
        private set

    /** 服务端当前最大 seq，轮询顺手带回来 */
    var serverChatSeq by mutableStateOf(0L)
        private set

    /** 已经看到哪一条。按房间持久化 —— 之前只存在内存里，一重启就把整段历史算成未读 */
    var lastSeenChatSeq by mutableStateOf(0L)
        private set

    var chatLoading by mutableStateOf(false)
        private set

    /** 聊天密钥是否已就位。没就位时发不出去，界面要能说清原因 */
    var chatKeyReady by mutableStateOf(false)
        private set

    /** 正在引用哪一条（点「引用」后挂在输入框上方） */
    var replyTarget by mutableStateOf<ChatMessage?>(null)

    /** 输入框草稿：退出去再回来还在，不怕手滑按错（发送后清空） */
    var chatDraft by mutableStateOf("")

    /** 快捷招呼语收不收起来 */
    var chatQuick by mutableStateOf(store.chatQuick)
        private set

    /** 后台消息通知开关 */
    var chatNotify by mutableStateOf(store.chatNotify)
        private set

    /** 我在这间厨房里的名字：判断一条消息是不是自己发的，靠它 */
    val myName: String get() = nick.ifBlank { if (role == Role.CHEF) "厨神" else "吃货" }

    /** 本机在这间厨房用过的名字（含改名前），自己发的消息一律不算未读 */
    var ownNames by mutableStateOf<Set<String>>(emptySet())
        private set

    private fun rememberOwnName(n: String) {
        val name = n.trim()
        if (name.isEmpty() || kitchen.code.isBlank()) return
        if (!ownNames.contains(name)) ownNames = ownNames + name
        store.addOwnName(kitchen.code, name)
    }

    /**
     * 未读只算**对方**发来的、seq 大于已读游标的消息。
     * 之前是 serverChatSeq - lastSeenChatSeq，自己发一句也会跳 +1，
     * 而且重启后游标归零，红点直接变成「整段历史」。
     */
    val unreadChat: Int
        get() = chat.count { m ->
            m.seq > lastSeenChatSeq && m.seq > 0 && m.from.isNotBlank() &&
                m.from != myName && !ownNames.contains(m.from)
        }.coerceAtMost(99)

    // —— 口令 ——
    /** 本机记住的口令（Keystore 加密存的）。空串表示没设过 */
    var pass by mutableStateOf("")
        private set

    /**
     * 云端这间厨房上了锁，而本机还没记住口令 → 先让用户输一次。
     * passRejected 是「本机记的口令被服务端拒了」：对方在别的设备上换了口令，
     * 这时不能装作没事继续轮询，得重新问一次，否则整个界面永远空白。
     */
    var passRejected by mutableStateOf(false)
        private set
    val needsUnlock: Boolean get() = kitchen.hasPass && (pass.isBlank() || passRejected)

    /**
     * 云端明确回 404：这间厨房真的不在了（被清掉、或者换了服务器）。
     * 不清掉本机记录的话，界面会一直拿本地缓存装作一切正常，发什么都失败。
     */
    var kitchenGone by mutableStateOf(false)
        private set

    // —— 额度（开发模式） ——
    var usage by mutableStateOf<Usage?>(null)
        private set
    var usageLoading by mutableStateOf(false)
        private set

    // —— 做菜过程：正在做的那些，供观看端渲染 ——
    var cookStates by mutableStateOf<Map<String, CookState>>(emptyMap())
        private set

    /** 做菜小游戏开关：关掉就是原来的「接单 → 完成」两键 */
    var cookGame by mutableStateOf(store.cookGame)
        private set

    fun toggleCookGame(on: Boolean) {
        cookGame = on
        store.cookGame = on
    }

    // —— 灶台小游戏：本机先记，云端那份是「另外再报一次」 ——
    var arcadeBest by mutableStateOf(store.loadArcade())
        private set

    var arcadeBestLevel by mutableStateOf(store.loadArcadeLevel())
        private set

    /** 厨房里的成绩榜：游戏 id → 每人的最好成绩。断网时是空的，只用本机纪录 */
    var arcadeBoard by mutableStateOf<Map<String, List<ArcadeScore>>>(emptyMap())
        private set

    // —— V2.0 今日营业额（四个游戏共用，跨天清零）与各游戏上一局分数 ——
    var dailyRevenue by mutableStateOf(store.dailyRevenue())
        private set

    var dailyNodes by mutableStateOf(store.dailyNodes())
        private set

    var arcadeLast by mutableStateOf(store.loadArcadeLast())
        private set

    /** 通关记录：{游戏 id}。有的游戏才在开局说明页露出「无尽模式」开关（默认隐藏、默认关闭） */
    var arcadeCleared by mutableStateOf(store.loadArcadeCleared())
        private set

    fun isCleared(gameId: String): Boolean = gameId in arcadeCleared

    fun markArcadeCleared(gameId: String) {
        if (gameId in arcadeCleared) return
        arcadeCleared = arcadeCleared + gameId
        store.saveArcadeCleared(arcadeCleared)
    }

    /** 消耗性道具库存：{道具 id: 数量}，跨天保留 */
    var arcadeItems by mutableStateOf(store.loadArcadeItems())
        private set

    /** 用掉一个道具：库存里有才扣，返回是否扣成功 */
    fun consumeItem(id: String): Boolean {
        val have = arcadeItems[id] ?: 0
        if (have <= 0) return false
        arcadeItems = arcadeItems + (id to (have - 1))
        store.saveArcadeItems(arcadeItems)
        return true
    }

    fun itemCount(id: String): Int = arcadeItems[id] ?: 0

    /** 跨天刷新：今日营业额、节点与道具都是当天有效，过了零点自动归零/清空（进程常驻时也能生效） */
    fun syncArcadeDay() {
        val rev = store.dailyRevenue()
        val nodes = store.dailyNodes()
        val items = store.loadArcadeItems()
        if (rev != dailyRevenue) dailyRevenue = rev
        if (nodes != dailyNodes) dailyNodes = nodes
        if (items != arcadeItems) arcadeItems = items
    }

    fun lastScoreOf(gameId: String): Int = arcadeLast[gameId] ?: 0

    fun bestOf(gameId: String): Int = arcadeBest[gameId] ?: 0
    fun bestLevelOf(gameId: String): Int = arcadeBestLevel[gameId] ?: 0

    /** 交一局成绩；返回是否刷新了自己的纪录 */
    fun submitArcade(gameId: String, score: Int, level: Int): Boolean {
        var isNewRecord = false
        // 0 分不值得占榜：一局都没接到单就别往厨房榜上写名字
        if (score <= 0) return false
        syncArcadeDay()
        // 今日营业额：不论输赢都按本局得分往上推；每到 25% 解锁一个老板节点（一次性小奖励）
        arcadeLast = arcadeLast + (gameId to score)
        store.saveArcadeLast(arcadeLast)
        val nv = dailyRevenue + arcadeRevenue(gameId, score)
        val nn = maxOf(dailyNodes, nodesForRevenue(nv))
        val beforeN = dailyNodes
        dailyRevenue = nv
        if (nn > beforeN) {
            // 新跨过的节点：按当天配置给四个游戏各发消耗性道具（1-3 个，越强越少）
            val key = store.todayKeyString()
            val bag = HashMap(arcadeItems)
            val granted = ArrayList<String>()
            for (st in (beforeN + 1)..nn) {
                stageRewards(st, key).forEach { (item, qty) ->
                    bag[item.id] = (bag[item.id] ?: 0) + qty
                    granted.add("${item.name}×$qty")
                }
            }
            arcadeItems = bag
            store.saveArcadeItems(arcadeItems)
            if (granted.isNotEmpty()) {
                showBanner(
                    Banner(
                        ++bannerSeq,
                        "老板发道具啦：「${NODE_NAMES[(nn - 1).coerceIn(0, 3)]}」达成",
                        granted.joinToString(" · "),
                        Tokens.Green,
                        Glyph.Check
                    )
                )
            }
        }
        dailyNodes = nn
        store.saveDailyRevenue(dailyRevenue, dailyNodes)
        if (score > (arcadeBest[gameId] ?: 0)) {
            arcadeBest = arcadeBest + (gameId to score)
            store.saveArcade(arcadeBest)
            isNewRecord = true
        }
        if (level > (arcadeBestLevel[gameId] ?: 0)) {
            arcadeBestLevel = arcadeBestLevel + (gameId to level)
            store.saveArcadeLevel(arcadeBestLevel)
        }
        // 每一局按当前分数结算进榜（退出也结算），榜单自己按分数取前五
        val c = cloud
        val code = kitchen.code
        if (c != null && code.isNotBlank()) {
            val name = myName
            viewModelScope.launch {
                val ok = runCatching { c.pushArcade(code, gameId, name, score, level) }
                    .getOrDefault(false)
                if (ok) refreshArcade()
            }
        }
        return isNewRecord
    }

    /** 强制拉一次榜单：开局、进大厅时用，平时跟着 2 秒轮询一起更新 */
    fun refreshArcade() {
        val c = cloud ?: return
        val code = kitchen.code
        if (code.isBlank()) return
        viewModelScope.launch {
            val st = runCatching { c.pullDetailed(code, 0) }.getOrNull()?.second ?: return@launch
            // 服务端启动时已按 arcadeRule 统一清过旧榜，客户端不再按本机时间戳过滤，
            // 否则各手机 arcade_rule_at 不一致会把同伴刚上的成绩误删（同伴手机数据没上榜的根因）。
            arcadeBoard = st.arcade
        }
    }

    // —— 小游戏里的「喊搭子帮忙」——
    /**
     * 云端挂着的那条求助（含自己发的）。
     * 一间厨房同时只挂一条，所以两个人抢着求助时后来那位会看到「对方正等着」。
     */
    var assist by mutableStateOf<AssistReq?>(null)
        private set

    /** 我这次的进展："" 没发过 · wait 等回应 · ok 答应 · no 拒绝 · timeout 没人应 · offline 没网 */
    var myAssist by mutableStateOf("")
        private set

    private var assistAskToken = 0

    /** 刚在本机答过的那条，云端还没同步回来之前别再弹一次 */
    private var answeredAssistAt = 0L

    /** 对面在游戏里喊我：不是自己发的、还在等、我没答过 */
    val incomingAssist: AssistReq?
        get() {
            val a = assist ?: return null
            if (!a.waiting) return null
            if (a.from == myName || ownNames.contains(a.from)) return null
            if (a.at == answeredAssistAt) return null
            return a
        }

    fun askAssist(gameId: String, level: Int) {
        if (myAssist == "wait") return
        val c = cloud
        val code = kitchen.code
        if (c == null || code.isBlank()) {
            myAssist = "offline"
            return
        }
        val token = ++assistAskToken
        myAssist = "wait"
        viewModelScope.launch {
            val r = runCatching { c.askAssist(code, myName, gameId, level) }.getOrNull()
            if (assistAskToken != token) return@launch
            when {
                r == null -> myAssist = "offline"
                // 对方自己也卡在某款游戏里求着助，这次先让给他
                r.from != myName && r.from.isNotBlank() -> {
                    myAssist = "busy"
                    assist = r
                }
                !r.waiting -> myAssist = r.status
                else -> assist = r
            }
        }
        // 没人应就收摊：界面不能一直停在「等着」
        viewModelScope.launch {
            delay(45_000)
            if (assistAskToken == token && myAssist == "wait") {
                myAssist = "timeout"
                runCatching { c.clearAssist(code) }
            }
        }
    }

    fun answerAssist(accept: Boolean) {
        val a = incomingAssist ?: return
        val c = cloud ?: return
        val code = kitchen.code
        if (code.isBlank()) return
        answeredAssistAt = a.at
        assist = a.copy(
            status = if (accept) "ok" else "no",
            by = myName,
            answeredAt = System.currentTimeMillis()
        )
        viewModelScope.launch {
            val r = runCatching { c.answerAssist(code, myName, accept) }.getOrNull()
            // 没发出去就把卡片放回来，别装作已经答应了
            assist = r ?: a
            showBanner(
                Banner(
                    ++bannerSeq,
                    if (accept) "已经拉他一把" else "这次没应",
                    if (accept) "${a.from} 那局能接着打了" else "${a.from} 得自己重开一局",
                    if (accept) Tokens.Green else Tokens.InkSoft,
                    if (accept) Glyph.Check else Glyph.Close
                )
            )
        }
    }

    /** 复活用掉了（或者不等了）：把云端那条清掉，别让对方屏幕一直挂着 */
    fun consumeAssist() {
        myAssist = ""
        assist = null
        val c = cloud ?: return
        val code = kitchen.code
        if (code.isBlank()) return
        viewModelScope.launch { runCatching { c.clearAssist(code) } }
    }

    /** 推一步做菜进度，观看端靠它画动画 */    fun pushCookStep(orderId: String, stage: String, step: String, combo: Int, heat: Int) {
        val c = cloud ?: return
        val code = kitchen.code
        if (code.isBlank()) return
        viewModelScope.launch { c.pushCookStep(code, orderId, stage, step, combo, heat) }
    }

    /** 一单做完：先把成绩推上去，再照常出餐 */
    fun finishCookGame(orderId: String, score: Int, grade: String, combo: Int, heat: Int, dishName: String) {
        val c = cloud
        val code = kitchen.code
        if (c != null && code.isNotBlank()) {
            viewModelScope.launch { c.finishCook(code, orderId, score, grade, combo, heat, dishName) }
        }
        finishOrder(orderId)
    }

    // —— Release 发布（开发者模式） ——

    var releaseBusy by mutableStateOf(false)
        private set
    var releaseMsg by mutableStateOf("")
        private set
    var githubRepo by mutableStateOf(store.githubRepo)
        private set
    var hasGithubToken by mutableStateOf(store.loadGithubToken().isNotBlank())
        private set

    fun saveReleaseConfig(repo: String, token: String) {
        githubRepo = repo.trim()
        store.githubRepo = githubRepo
        if (token.isNotBlank()) {
            store.saveGithubToken(token)
            hasGithubToken = true
        }
    }

    fun clearGithubToken() {
        store.saveGithubToken("")
        hasGithubToken = false
        releaseMsg = "令牌已清掉"
    }

    fun releaseHint(msg: String) { releaseMsg = msg }

    /**
     * 上传一个本地 APK 到 GitHub Release。
     * 注意：只能传 cloud.server 留空的 public 包，自用包里带着真实云端地址。
     */
    fun publishRelease(tag: String, title: String, notes: String, uri: android.net.Uri, fileName: String) {
        // 正式包里没有这个入口，这里的短路是第二道门：就算哪天别处调到了，也发不出去
        if (!com.cheffoodie.app.BuildConfig.DEBUG) {
            releaseMsg = "正式版不发版"
            return
        }
        if (releaseBusy) return
        val token = store.loadGithubToken()
        if (token.isBlank()) { releaseMsg = "先在上面填访问令牌"; return }
        if (githubRepo.isBlank()) { releaseMsg = "先填仓库名，形如 用户名/仓库名"; return }
        releaseBusy = true
        releaseMsg = "准备中…"
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            try {
                val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }.getOrNull()
                }
                if (bytes == null || bytes.isEmpty()) { releaseMsg = "读不到这个文件"; return@launch }
                val res = com.cheffoodie.app.data.GithubRelease.publish(
                    token = token, repo = githubRepo, tag = tag.trim().ifBlank { "v1.2.0" },
                    title = title.ifBlank { tag }, notes = notes, fileName = fileName, apk = bytes
                ) { stage -> releaseMsg = stage }
                releaseMsg = if (res.ok) "已发布：${res.url}" else res.message
            } finally {
                releaseBusy = false
            }
        }
    }

    var stack by mutableStateOf<List<Route>>(initialStack())
        private set

    /** 待填写拒绝原因的订单 id（驱动拒单弹层） */
    var pendingReject by mutableStateOf<String?>(null)

    /** 待评价的订单 id（驱动评价弹层） */
    var pendingReview by mutableStateOf<String?>(null)

    /** 是否正在开「点一道菜单外的菜」弹层 */
    var pendingCustomDish by mutableStateOf(false)

    private var cloud: CloudClient? =
        if (serverUrl.isNotBlank()) CloudClient(serverUrl) { CloudClient.fingerprint(pass) } else null
    private var lastRev = 0L
    private var synced = false
    private var polling = false

    init {
        loadLocalChat()
        loadStoredPass()
        migratePrices()
        migrateSichuan()
        // 接单改成单关无尽后「关卡」存的是秒数，老记录先清掉那一条
        store.migrateCatchLevel()
        arcadeBestLevel = store.loadArcadeLevel()
        seedPantryIfEmpty()
        refreshFavorites()
        refreshHidden()
        startPolling()
    }

    /** 老厨房升级上来时没有食材清单，先铺一份底，厨师照着删改比面对空白页快 */
    private fun seedPantryIfEmpty() {
        if (role != Role.CHEF) return
        if (pantry.items.isNotEmpty() || pantry.updatedAt > 0L) return
        if (dishes.isEmpty() || kitchen.code.isBlank()) return
        pantry = Pantry(
            items = seedPantry(),
            updatedAt = System.currentTimeMillis(),
            updatedBy = kitchen.chefName.ifBlank { nick }
        )
        store.savePantry(pantry)
        val snapshot = pantry
        pushEdits(pantry = true) { c, k -> c.pushPantry(k, snapshot) }
    }

    private var bannerSeq = 0L

    private fun initialStack(): List<Route> = when {
        role == Role.NONE -> listOf(Route.RolePick)
        kitchen.code.isBlank() -> listOf(Route.Setup)
        role == Role.CHEF -> listOf(Route.ChefHome)
        else -> listOf(Route.Menu)
    }

    // —— 导航 ——
    val current: Route get() = stack.last()
    fun push(r: Route) { stack = stack + r }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    fun root(r: Route) { stack = listOf(r) }

    // —— 角色 ——
    fun pickRole(r: Role) {
        role = r
        store.role = r
        // 一律先到「厨房」页：本机有记录就先给一张「回到上次那间」的卡，
        // 想重新开一间也在同一页，不用先清数据。
        root(Route.Setup)
    }

    /** 切到某个角色时，把刚发生的事补一句提示（同机演示时的"对方反应"） */
    private fun replayRecentFor(r: Role) {
        val now = System.currentTimeMillis()
        if (r == Role.CHEF) {
            val p = orders.firstOrNull { it.status == OrderStatus.PENDING && now - it.createdAt < 180_000 }
            if (p != null) {
                showBanner(
                    Banner(++bannerSeq, "有一单在等你", "${p.fromName} 点了 ${p.count} 份，共 ¥${p.total.toInt()}", Tokens.Tomato, Glyph.Bell)
                )
                Sound.play(Sound.Cue.CHIME, force = soundOn)
            }
        } else {
            val h = orders.firstOrNull { it.handledAt != null && now - it.handledAt!! < 180_000 }
            if (h != null) {
                if (h.status == OrderStatus.ACCEPTED) {
                    showBanner(Banner(++bannerSeq, "厨神接单了", "「${h.items.first().name}」正在做", Tokens.Green, Glyph.Pot))
                    Sound.play(Sound.Cue.ACCEPT, force = soundOn)
                } else if (h.status == OrderStatus.REJECTED) {
                    showBanner(Banner(++bannerSeq, "这单被拒了", h.rejectReason ?: "今天做不了", Tokens.Red, Glyph.Close))
                    Sound.play(Sound.Cue.REJECT, force = soundOn)
                }
            }
        }
    }

    fun backToRolePick() {
        stack = listOf(Route.RolePick)
    }

    /**
     * 放弃进这间上了锁的厨房。
     * 光把栈退回角色选择没用 —— needsUnlock 还成立，闸门会立刻又弹出来，人就卡死在里面了。
     * 所以连本地这间房的状态一起清掉，闸门才真正消失。
     */
    fun abandonLockedKitchen() {
        kitchen = Kitchen()
        store.saveKitchen(kitchen)
        dishes = emptyList()
        orders = emptyList()
        stack = listOf(Route.RolePick)
    }

    /**
     * 忘掉本机这间已经不在云端的厨房，回到「开一间 / 进一间」。
     * 口令一起清：它既是门牌也是备份密钥，留着只会让人以为还能打开旧房。
     */
    fun forgetGoneKitchen() {
        kitchen = Kitchen()
        store.saveKitchen(kitchen)
        pass = ""
        dishes = emptyList()
        orders = emptyList()
        cookStates = emptyMap()
        kitchenGone = false
        connected = false
        stack = listOf(Route.RolePick)
    }

    // —— 厨房 ——
    /**
     * 开一间新房。
     * 口令现在就是门牌 —— 云端必须先登记成功，否则本机这间房谁也进不来，
     * 所以这一步不允许离线乐观创建。
     */
    fun createKitchen(name: String, passInput: String, onDone: (Boolean, String) -> Unit) {
        val p = normPass(passInput)
        if (p.isEmpty()) { onDone(false, "先想一句话当口令"); return }
        if (p.codePointCount(0, p.length) > 20) { onDone(false, "口令最多 20 个字符"); return }
        val c = cloud
        if (c == null) { onDone(false, "开张要先联网，检查一下云端地址"); return }

        val chef = name.ifBlank { "厨神" }
        viewModelScope.launch {
            val r = c.createKitchen(chef, p)
            if (!r.ok) {
                onDone(false, r.error.ifBlank { "开张没成功，检查网络后再试" })
                return@launch
            }
            kitchen = Kitchen(code = r.code, chefName = chef, isOpen = true, hasPass = true)
            nick = chef
            store.nickName = nick
            rememberOwnName(chef)
            store.lastCode = r.code
            store.saveKitchen(kitchen)
            // 口令自己这一份也留住：备份加密要用它，两台手机得是同一句
            pass = p
            passRejected = false
            store.savePass(r.code, p)
            role = Role.CHEF
            store.role = role
            val seed = seedDishes()
            dishes = seed
            store.saveDishes(seed)
            pantry = Pantry(items = seedPantry(), updatedAt = System.currentTimeMillis(), updatedBy = nick)
            store.savePantry(pantry)
            connected = true
            lastRev = 0; synced = false
            root(Route.ChefHome)
            onDone(true, "")

            seed.forEach { c.pushDish(r.code, it) }
            c.pushPantry(r.code, pantry)
            // 建房当场把聊天密钥立起来：对方一进门就能拆开，不必等谁先发第一句
            ensureChatKey()
            startWatchIfNeeded()
        }
    }

    /**
     * 吃货进门：只输一句口令。
     * 口令能定位到房间，就等于钥匙已经验过了，不必再单独解锁一次。
     */
    fun joinKitchen(passInput: String, name: String, onDone: (Boolean, String) -> Unit) {
        val p = normPass(passInput)
        if (p.isEmpty()) { onDone(false, "口令不能为空"); return }
        val c = cloud
        if (c == null) { onDone(false, "进厨房要先联网"); return }

        val who = name.ifBlank { "吃货" }
        viewModelScope.launch {
            val r = c.openByPass(p)
            if (!r.ok) {
                onDone(false, r.error.ifBlank { "没找到这间厨房" })
                return@launch
            }
            kitchen = Kitchen(
                code = r.code,
                chefName = r.chefName.ifBlank { "厨神" },
                isOpen = true,
                hasPass = true
            )
            nick = who
            store.nickName = nick
            rememberOwnName(who)
            store.lastCode = r.code
            store.saveKitchen(kitchen)
            pass = p
            passRejected = false
            store.savePass(r.code, p)
            role = Role.FOODIE
            store.role = role
            root(Route.Menu)
            onDone(true, "")

            val st = c.pull(r.code, 0)
            if (st == null) {
                connected = false
            } else {
                applyState(st, notify = false)
                lastRev = st.rev; synced = true; connected = true
                loadLocalChat()
            }
            ensureChatKey()
            startWatchIfNeeded()
        }
    }

    /** 从已有房间进入（记住的厨房） */
    fun enterRemembered() {
        if (kitchen.code.isBlank()) return
        loadLocalChat()
        loadStoredPass()
        root(if (role == Role.CHEF) Route.ChefHome else Route.Menu)
        seedPantryIfEmpty()
    }

    fun setOpen(open: Boolean) {
        kitchen = kitchen.copy(isOpen = open)
        store.saveKitchen(kitchen)
        push { c, k -> c.setKitchen(k, open, kitchen.chefName) }
    }

    fun renameKitchen(name: String) {
        kitchen = kitchen.copy(chefName = name.ifBlank { kitchen.chefName })
        store.saveKitchen(kitchen)
        push { c, k -> c.setKitchen(k, kitchen.isOpen, kitchen.chefName) }
    }

    // —— 菜品 ——
    fun upsertDish(dish: Dish) {
        val exists = dishes.any { it.id == dish.id }
        dishes = if (exists) dishes.map { if (it.id == dish.id) dish else it } else dishes + dish
        store.saveDishes(dishes)

        // 开发模式：连配图上传也攒到「同步」那一下，避免边调边刷云端
        if (devMode) {
            dirtyDishes = dirtyDishes + dish.id
            return
        }

        val localPhoto = dish.photo
        val hasLocalPhoto = localPhoto != null && !localPhoto.startsWith("http")
        // 本机绝对路径对另一台手机没有意义，推之前先摘掉，对端会回落到插画
        val remoteSafe = if (hasLocalPhoto) dish.copy(photo = null) else dish

        // 开发模式・照片上云：本地图先压小再传，换成公网地址，两台手机都看得见
        if (cloudPhotos && localPhoto != null && hasLocalPhoto) {
            val c = cloud
            val code = kitchen.code
            if (c == null || code.isBlank()) {
                push { cl, k -> cl.pushDish(k, remoteSafe) }
                return
            }
            viewModelScope.launch {
                val bytes = store.compressForUpload(localPhoto)
                val url = bytes?.let {
                    c.uploadPhoto(
                        code,
                        android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP)
                    )
                }
                if (url != null) {
                    val updated = dish.copy(photo = url)
                    dishes = dishes.map { if (it.id == updated.id) updated else it }
                    store.saveDishes(dishes)
                    c.pushDish(code, updated)
                    connected = true
                    showBanner(
                        Banner(++bannerSeq, "配图已上云", "他那边也能看到这张照片了", Tokens.Green, Glyph.Check)
                    )
                } else {
                    c.pushDish(code, remoteSafe)
                    showBanner(
                        Banner(++bannerSeq, "照片没能上云", "本机还能看到，他那边先用插画顶上", Tokens.Red, Glyph.Close)
                    )
                }
            }
            return
        }
        push { c, k -> c.pushDish(k, remoteSafe) }
    }

    fun deleteDish(id: String) {
        dishes = dishes.filterNot { it.id == id }
        store.saveDishes(dishes)
        cart = cart.filterNot { it.dish.id == id }
        pushEdits(dishIds = setOf(id)) { c, k -> c.deleteDish(k, id) }
    }

    fun toggleDish(id: String) {
        dishes = dishes.map { if (it.id == id) it.copy(available = !it.available) else it }
        store.saveDishes(dishes)
        val changed = dishes.firstOrNull { it.id == id }
        if (changed != null) pushEdits(dishIds = setOf(id)) { c, k -> c.pushDish(k, changed) }
    }

    fun dishById(id: String): Dish? = dishes.firstOrNull { it.id == id }

    // —— 今天的食材 ——
    /** 厨师动一次清单，就记一次时间与改动人，两端看到的都是这个时刻 */
    private fun commitPantry(items: List<Ingredient>, silent: Boolean = true) {
        pantry = pantry.copy(
            items = items,
            updatedAt = System.currentTimeMillis(),
            updatedBy = nick
        )
        store.savePantry(pantry)
        val snapshot = pantry
        pushEdits(pantry = true) { c, k -> c.pushPantry(k, snapshot) }
        if (!silent) Sound.play(Sound.Cue.TAP, force = soundOn)
    }

    fun addIngredient(name: String, stock: Stock = Stock.ENOUGH, note: String = "") {
        val clean = name.trim().take(16)
        if (clean.isBlank()) return
        val exists = pantry.items.any { it.name == clean }
        if (exists) return
        commitPantry(pantry.items + Ingredient(name = clean, stock = stock, note = note.take(24)))
    }

    fun removeIngredient(id: String) {
        commitPantry(pantry.items.filterNot { it.id == id })
    }

    /** 点一下在「充足 → 不多了 → 没了」之间轮转，比开弹层选快 */
    fun cycleIngredient(id: String) {
        commitPantry(
            pantry.items.map {
                if (it.id != id) it else it.copy(
                    stock = when (it.stock) {
                        Stock.ENOUGH -> Stock.LOW
                        Stock.LOW -> Stock.OUT
                        Stock.OUT -> Stock.ENOUGH
                    },
                    updatedAt = System.currentTimeMillis()
                )
            }
        )
    }

    fun renameIngredient(id: String, name: String) {
        val clean = name.trim().take(16)
        if (clean.isBlank()) return
        commitPantry(
            pantry.items.map {
                if (it.id != id) it else it.copy(name = clean, updatedAt = System.currentTimeMillis())
            }
        )
    }

    /** 吃货催更：记一笔时间与留言，厨师那边会收到提示 */
    fun pingPantry(note: String = "") {
        val ping = PantryPing(at = System.currentTimeMillis(), by = nick, note = note.take(30))
        pantry = pantry.copy(ping = ping)
        store.savePantry(pantry)
        val c = cloud
        val code = kitchen.code
        if (c != null && code.isNotBlank()) {
            viewModelScope.launch { connected = c.pingPantry(code, nick, ping.note) }
        }
        Sound.play(Sound.Cue.TAP, force = soundOn)
        showBanner(
            Banner(
                ++bannerSeq,
                "已提醒厨神",
                "他那边会看到「${nick} 提醒更新食材」",
                Tokens.Caramel,
                Glyph.Bell
            )
        )
    }

    fun onRemotePantryChanged() {
        if (role != Role.FOODIE) return
        showBanner(
            Banner(
                ++bannerSeq,
                "食材更新了",
                "厨神刚改过今天的食材，去看看",
                Tokens.Green,
                Glyph.Check
            )
        )
        Sound.play(Sound.Cue.CHIME, force = soundOn)
    }

    fun onRemotePantryPing() {
        if (role != Role.CHEF) return
        val who = pantry.ping?.by?.ifBlank { "吃货" } ?: "吃货"
        showBanner(
            Banner(
                ++bannerSeq,
                "吃货在催食材",
                "$who 提醒你更新一下今天的食材",
                Tokens.Caramel,
                Glyph.Bell
            )
        )
        Sound.play(Sound.Cue.CHIME, force = soundOn)
    }

    // —— 购物车 ——
    fun addToCart(dishId: String, delta: Int = 1) {
        val d = dishById(dishId) ?: return
        if (delta > 0 && !d.available) return
        val idx = cart.indexOfFirst { it.dish.id == dishId }
        val q = ((cart.getOrNull(idx)?.qty ?: 0) + delta).coerceAtLeast(0)
        cart = when {
            idx < 0 && q > 0 -> cart + CartLine(d, q)
            idx < 0 -> cart
            q == 0 -> cart.filterIndexed { i, _ -> i != idx }
            else -> cart.mapIndexed { i, l -> if (i == idx) l.copy(qty = q) else l }
        }
        Sound.play(Sound.Cue.TAP, force = soundOn)
    }

    /** 菜单上没有的菜：吃货自己提，名字、价钱、要求都由吃货给 */
    fun addCustomDish(name: String, price: Double, note: String) {
        if (name.isBlank() || price <= 0) return
        val d = Dish(
            id = "custom-" + UUID.randomUUID().toString().take(8),
            name = name.trim(),
            price = price,
            category = "自定义",
            desc = note.trim().ifBlank { "想吃点菜单上没有的" },
            minutes = 20,
            art = -1,
            available = true
        )
        cart = cart + CartLine(d, 1, note.trim())
        Sound.play(Sound.Cue.TAP, force = soundOn)
        showBanner(
            Banner(++bannerSeq, "已加进购物车", "厨神会看到你想吃「${d.name}」", Tokens.Tomato, Glyph.Pot)
        )
    }

    fun setLineNote(dishId: String, note: String) {
        cart = cart.map { if (it.dish.id == dishId) it.copy(note = note.take(30)) else it }
    }

    fun removeLine(dishId: String) {
        cart = cart.filterNot { it.dish.id == dishId }
    }

    fun clearCart() { cart = emptyList() }

    val cartLines: List<CartLine>
        get() = cart.mapNotNull { line ->
            // 普通菜实时跟随菜单（改价立刻生效），自定义菜用自己带的那份
            if (line.dish.id.startsWith("custom-")) line
            else dishById(line.dish.id)?.let { line.copy(dish = it) }
        }

    val cartTotal: Double get() = cartLines.sumOf { it.dish.price * it.qty }
    val cartCount: Int get() = cartLines.sumOf { it.qty }

    // —— 下单 ——
    fun placeOrder(note: String): Order? {
        if (cartLines.isEmpty()) return null
        val order = Order(
            items = cartLines.map {
                OrderItem(
                    dishId = it.dish.id,
                    name = it.dish.name,
                    price = it.dish.price,
                    qty = it.qty,
                    note = it.note.trim(),
                    custom = it.dish.id.startsWith("custom-")
                )
            },
            total = cartTotal,
            note = note.trim(),
            fromName = nick.ifBlank { "吃货" },
            status = OrderStatus.PENDING
        )
        orders = (listOf(order) + orders).sortedByDescending { it.createdAt }
        store.saveOrders(orders)
        cart = emptyList()
        push { c, k -> c.pushOrder(k, order) }
        // 下单成功：吃货听到上行双音，并把"等待接单"作为反馈
        showBanner(
            Banner(
                id = ++bannerSeq,
                title = "下单成功",
                desc = "已通知厨神，等 TA 接单",
                tone = Tokens.Green,
                glyph = Glyph.Check
            )
        )
        Sound.play(Sound.Cue.CHIME, force = soundOn)
        root(Route.Track)
        return order
    }

    fun acceptOrder(orderId: String) {
        val o = orders.firstOrNull { it.id == orderId } ?: return
        orders = orders.map {
            if (it.id == orderId) it.copy(status = OrderStatus.ACCEPTED, handledAt = System.currentTimeMillis()) else it
        }
        store.saveOrders(orders)
        push { c, k -> c.orderAction(k, orderId, "accept") }
        showBanner(
            Banner(
                id = ++bannerSeq,
                title = "已接单",
                desc = "「${o.items.first().name}」开始下锅了",
                tone = Tokens.Green,
                glyph = Glyph.Pot
            )
        )
        Sound.play(Sound.Cue.ACCEPT, force = soundOn)
    }

    fun rejectOrder(orderId: String, reason: String) {
        val o = orders.firstOrNull { it.id == orderId } ?: return
        orders = orders.map {
            if (it.id == orderId) it.copy(
                status = OrderStatus.REJECTED,
                rejectReason = reason.ifBlank { "今天做不了这道菜" },
                handledAt = System.currentTimeMillis()
            ) else it
        }
        store.saveOrders(orders)
        push { c, k -> c.orderAction(k, orderId, "reject", reason) }
        showBanner(
            Banner(
                id = ++bannerSeq,
                title = "已拒绝",
                desc = "已告诉${o.fromName}：${reason.ifBlank { "今天做不了" }}",
                tone = Tokens.Red,
                glyph = Glyph.Close
            )
        )
        Sound.play(Sound.Cue.REJECT, force = soundOn)
    }

    fun finishOrder(orderId: String) {
        orders = orders.map { if (it.id == orderId) it.copy(status = OrderStatus.DONE) else it }
        store.saveOrders(orders)
        push { c, k -> c.orderAction(k, orderId, "done") }
        showBanner(
            Banner(++bannerSeq, "出餐了", "已经告诉${orders.firstOrNull { it.id == orderId }?.fromName ?: "他"}，可以开吃", Tokens.Green, Glyph.Check)
        )
    }

    /** 开发模式专用：清掉一条订单记录（测试数据、误单），两端都会同步消失 */
    fun deleteOrder(orderId: String) {
        if (!devMode) return
        val o = orders.firstOrNull { it.id == orderId } ?: return
        orders = orders.filterNot { it.id == orderId }
        store.saveOrders(orders)
        push { c, k -> c.deleteOrder(k, orderId) }
        showBanner(
            Banner(
                ++bannerSeq,
                "订单已删除",
                "${o.fromName} 那单（${o.items.firstOrNull()?.name ?: "—"}）已经清掉",
                Tokens.Red,
                Glyph.Trash
            )
        )
    }

    /** 吃货给已完成的订单打分 */
    fun reviewOrder(orderId: String, stars: Int, text: String) {
        if (stars < 1) return
        val clean = text.trim().take(60)
        orders = orders.map {
            if (it.id == orderId) {
                it.copy(stars = stars, reviewText = clean, reviewedAt = System.currentTimeMillis())
            } else it
        }
        store.saveOrders(orders)
        push { c, k -> c.reviewOrder(k, orderId, stars, clean) }
        Sound.play(Sound.Cue.CHIME, force = soundOn)
        showBanner(
            Banner(
                ++bannerSeq,
                "评价已送出",
                if (stars >= 4) "厨神看到这条会乐一会儿" else "厨神会照着你说的改",
                Tokens.Gold,
                Glyph.Star
            )
        )
    }

    /** 吃货端拉到的对方动作（云端轮询时调用） */
    fun onRemoteAccepted(orderId: String) {
        if (role != Role.FOODIE) return
        val o = orders.firstOrNull { it.id == orderId } ?: return
        showBanner(
            Banner(++bannerSeq, "厨神接单了", "「${o.items.first().name}」正在做，请稍等", Tokens.Green, Glyph.Pot)
        )
        Sound.play(Sound.Cue.ACCEPT, force = soundOn)
    }

    fun onRemoteRejected(orderId: String) {
        if (role != Role.FOODIE) return
        val o = orders.firstOrNull { it.id == orderId } ?: return
        showBanner(
            Banner(++bannerSeq, "厨神拒绝了订单", o.rejectReason ?: "今天做不了这道菜", Tokens.Red, Glyph.Close)
        )
        Sound.play(Sound.Cue.REJECT, force = soundOn)
    }

    fun onRemoteNewOrder(orderId: String) {
        if (role != Role.CHEF) return
        val o = orders.firstOrNull { it.id == orderId } ?: return
        showBanner(
            Banner(++bannerSeq, "新订单来了", "${o.fromName} 点了 ${o.count} 份，共 ¥${o.total.toInt()}", Tokens.Tomato, Glyph.Bell)
        )
        Sound.play(Sound.Cue.CHIME, force = soundOn)
    }

    fun onRemoteDone(orderId: String) {
        if (role != Role.FOODIE) return
        val o = orders.firstOrNull { it.id == orderId } ?: return
        showBanner(
            Banner(++bannerSeq, "出餐啦", "「${o.items.first().name}」好了，顺手给个评价？", Tokens.Green, Glyph.Check)
        )
        Sound.play(Sound.Cue.ACCEPT, force = soundOn)
    }

    fun onRemoteReviewed(orderId: String) {
        if (role != Role.CHEF) return
        val o = orders.firstOrNull { it.id == orderId } ?: return
        showBanner(
            Banner(
                ++bannerSeq,
                "收到一条评价",
                "${o.fromName} 打了 ${o.stars} 星${if (o.reviewText.isBlank()) "" else "：${o.reviewText}"}",
                Tokens.Gold,
                Glyph.Star
            )
        )
        Sound.play(Sound.Cue.CHIME, force = soundOn)
    }

    // —— 提示 ——
    private fun showBanner(b: Banner) {
        banner = b
        viewModelScope.launch {
            delay(3200)
            if (banner?.id == b.id) banner = null
        }
    }

    fun dismissBanner() { banner = null }

    fun toggleSound() {
        soundOn = !soundOn
        store.soundOn = soundOn
        if (soundOn) Sound.play(Sound.Cue.ACCEPT, force = true)
    }

    fun pickCatchMouth(style: Int) {
        catchMouth = style.coerceIn(0, 3)
        store.catchMouth = catchMouth
    }

    /** 开发模式：关掉时连带收回依赖它的实验开关，并把攒着的改动推上去 */
    fun toggleDevMode(on: Boolean) {
        val wasOn = devMode
        devMode = on
        store.devMode = on
        if (!on) {
            cloudPhotos = false
            store.cloudPhotos = false
            if (wasOn && pendingSync > 0) syncNow()
        }
        showBanner(
            Banner(
                ++bannerSeq,
                if (on) "开发模式已开" else "开发模式已关",
                if (on) "改动先存本机，点「同步到云端」才推上去" else "改一处推一处，实验性选项已收起",
                Tokens.InkSoft,
                Glyph.Switch
            )
        )
    }

    fun toggleCloudPhotos(on: Boolean) {
        if (!devMode) return
        cloudPhotos = on
        store.cloudPhotos = on
        showBanner(
            Banner(
                ++bannerSeq,
                if (on) "菜品照片会上云" else "照片只留在本机",
                if (on) "新配的照片两台手机都能看到" else "对端只能看到内置插画",
                if (on) Tokens.Green else Tokens.InkSoft,
                if (on) Glyph.Check else Glyph.Camera
            )
        )
    }

    fun setServer(url: String) {
        serverUrl = url.trim()
        store.serverUrl = serverUrl
        cloud = if (serverUrl.isBlank()) null else CloudClient(serverUrl) { CloudClient.fingerprint(pass) }
        connected = false
        lastRev = 0; synced = false
    }

    fun updateNick(v: String) {
        nick = v
        store.nickName = v
    }

    fun resetAll() {
        store.clearAll()
        role = Role.NONE
        kitchen = Kitchen()
        dishes = emptyList()
        orders = emptyList()
        cart = emptyList()
        pantry = Pantry()
        cloudPhotos = false
        devMode = false
        dirtyDishes = emptySet()
        dirtyPantry = false
        root(Route.RolePick)
    }

    // —— 云端同步 ——

    // —— 聊天 ——

    private fun loadLocalChat() {
        val code = kitchen.code
        chat = if (code.isBlank()) emptyList() else store.loadChat(code).sortedBy { it.at }
        ownNames = if (code.isBlank()) emptySet() else store.ownNames(code)
        val saved = if (code.isBlank()) 0L else store.chatSeenSeq(code)
        // 老用户升级上来时没有游标：把现存历史视为「已看过」，
        // 否则一进门就是 99+，红点从此再也消不掉。
        val top = chat.maxOfOrNull { it.seq } ?: 0L
        lastSeenChatSeq = if (saved > 0L) saved else top
        if (code.isNotBlank() && saved == 0L && top > 0L) store.saveChatSeen(code, top)
        // 老用户升级上来还没有「通知水位」：从已读处起算，别把看过的历史再推一遍通知。
        // （没读过且本地没历史时保持 0，这样后台守候会把新来的第一条也正常提醒出来）
        if (code.isNotBlank() && lastSeenChatSeq > 0L && store.chatNotifySeq(code) == 0L) {
            store.saveChatNotifySeq(code, lastSeenChatSeq)
        }
        chatKey = null
        chatSalt = ""
        chatKeyReady = false
    }

    // —— 聊天密钥 ——

    private var chatKey: ByteArray? = null
    private var chatSalt: String = ""
    private val chatKeyLock = kotlinx.coroutines.sync.Mutex()

    private fun cacheChatKey(key: ByteArray, saltB64: String) {
        chatKey = key
        chatSalt = saltB64
        chatKeyReady = true
        val code = kitchen.code
        if (code.isNotBlank()) store.saveChatKey(code, key, saltB64)
    }

    /**
     * 拿到这间厨房的聊天密钥。
     *
     * 首次进来时云端还没有：客户端生成一把，用口令派生的 KEK 包好推上去。
     * 以后任何一台设备只要口令对得上，就能把同一把钥匙拆出来 —— 而云端始终握着的是密文。
     *
     * 三种拿不到的情况一律返回 null，绝不在「拆不开」的时候覆盖云端的包裹：
     * 那会把另一台手机能读的历史一起作废。
     */
    private suspend fun ensureChatKey(force: Boolean = false): ByteArray? {
        chatKeyLock.lock()
        try {
            val code = kitchen.code
            val c = cloud
            if (code.isBlank() || c == null || pass.isBlank()) return null
            if (!force) {
                chatKey?.let { return it }
                store.loadChatKey(code)?.let { (k, salt) ->
                    if (salt.isNotBlank()) { cacheChatKey(k, salt); return k }
                }
            }

            val meta = c.fetchChatKey(code) ?: return null
            if (meta.wrap.isNotBlank() && meta.salt.isNotBlank()) {
                val k = ChatCrypto.unwrapKey(meta.wrap, pass, meta.salt) ?: return null
                cacheChatKey(k, meta.salt)
                return k
            }

            val fresh = ChatCrypto.newKey()
            val saltB64 = ChatCrypto.b64(ChatCrypto.newSalt())
            val salt = ChatCrypto.unb64(saltB64) ?: return null
            val wrap = ChatCrypto.wrapKey(fresh, pass, salt) ?: return null
            if (!c.pushChatKey(code, saltB64, wrap)) return null
            cacheChatKey(fresh, saltB64)
            return fresh
        } finally {
            chatKeyLock.unlock()
        }
    }

    /** 改口令后用新口令重新包一次聊天密钥：历史消息照旧能读，云端换的只是外壳 */
    private suspend fun rewrapChatKey(newPass: String): Boolean {
        val code = kitchen.code
        val c = cloud ?: return false
        if (code.isBlank()) return false
        val cached = store.loadChatKey(code)
        val key = chatKey ?: cached?.first ?: return false
        val saltB64 = chatSalt.ifBlank { cached?.second.orEmpty() }
        val salt = ChatCrypto.unb64(saltB64) ?: return false
        val wrap = ChatCrypto.wrapKey(key, newPass, salt) ?: return false
        if (!c.pushChatKey(code, saltB64, wrap)) return false
        chatKey = key
        chatSalt = saltB64
        chatKeyReady = true
        store.saveChatKey(code, key, saltB64)
        return true
    }

    /** 解一条下行消息：云端给的是密文，本机看完就只留明文 */
    private fun decryptOne(m: ChatMessage, key: ByteArray?, code: String): ChatMessage {
        if (m.enc.isBlank()) return m
        if (key == null) return m.copy(text = "加密消息 · 本机还没拿到钥匙", enc = "")
        val plain = ChatCrypto.open(m.enc, key, code) ?: return m.copy(text = "这条打不开了（口令换过？）", enc = "")
        val o = runCatching { org.json.JSONObject(plain) }.getOrNull()
            ?: return m.copy(text = plain, enc = "")
        val r = o.optJSONObject("r")?.let {
            ChatReply(it.optString("id"), it.optString("from"), it.optString("p"))
        }
        return m.copy(text = o.optString("t"), reply = r, enc = "")
    }

    /** 上行载荷：正文和引用一起加密，云端连「在回复哪一句」都看不到 */
    private fun payloadOf(m: ChatMessage): String {
        val o = org.json.JSONObject().put("t", m.text)
        m.reply?.let { r ->
            o.put("r", org.json.JSONObject().put("id", r.id).put("from", r.from).put("p", r.preview))
        }
        return o.toString()
    }

    /** 口令从本机读回来（Keystore 解密），换厨房时也要重读 */
    private fun loadStoredPass() {
        pass = if (kitchen.code.isBlank()) "" else store.loadPass(kitchen.code)
    }

    /** 拉取期间又来了新消息：这次拉完再补拉一次，别把新消息吞掉 */
    private var chatRefreshQueued = false

    /** 增量拉取：只取 seq 大于本机游标的部分，拿到密文就地解开再落盘 */
    fun refreshChat(onDone: (() -> Unit)? = null) {
        val c = cloud
        val code = kitchen.code
        if (c == null || code.isBlank()) { onDone?.invoke(); return }
        if (chatLoading) { chatRefreshQueued = true; onDone?.invoke(); return }
        chatLoading = true
        viewModelScope.launch {
            try {
                var rounds = 0
                do {
                    chatRefreshQueued = false
                    val key = ensureChatKey()
                    val cursor = chat.maxOfOrNull { it.seq } ?: 0L
                    val res = c.fetchChat(code, cursor)
                    if (res != null) {
                        val (seq, list) = res
                        if (list.isNotEmpty()) {
                            val plain = list.map { decryptOne(it, key, code) }
                            chat = (chat + plain).distinctBy { it.id }.sortedBy { it.at }
                            store.saveChat(code, chat)
                        }
                        if (seq > serverChatSeq) serverChatSeq = seq
                    }
                    rounds += 1
                } while (chatRefreshQueued && rounds < 3)
            } finally {
                chatLoading = false
                chatRefreshQueued = false
                // 正站在聊天页：拉下来的就算看过了，红点别自己亮着
                if (current is Route.Chat) markChatSeen()
                onDone?.invoke()
            }
        }
    }

    fun markChatSeen() {
        val top = maxOf(serverChatSeq, chat.maxOfOrNull { it.seq } ?: 0L)
        if (kitchen.code.isNotBlank()) store.saveChatSeen(kitchen.code, top)
        if (top > lastSeenChatSeq) lastSeenChatSeq = top
        ChatNotifier.clear(getApplication())
    }

    fun openChat() {
        loadLocalChat()
        push(Route.Chat)
        markChatSeen()
        refreshChat()
    }

    fun toggleChatQuick(on: Boolean) {
        chatQuick = on
        store.chatQuick = on
    }

    fun toggleChatNotify(on: Boolean) {
        chatNotify = on
        store.chatNotify = on
        val ctx = getApplication<Application>()
        if (on) ChatWatchService.start(ctx) else ChatWatchService.stop(ctx)
        if (!on) ChatNotifier.clear(ctx)
    }

    /**
     * 建房/进房之后把后台守候拉起来。
     *
     * 之前只在两处启动：App 冷启动时（那时还没厨房，条件不成立）和设置里的开关。
     * 结果默认开着通知的新用户，从开张那一刻起就永远收不到后台提醒 —— 必须先手动关一次再开。
     */
    private fun startWatchIfNeeded() {
        if (!chatNotify || store.lastCode.isBlank()) return
        ChatWatchService.start(getApplication())
    }

    /** 引用某一条：挂在输入框上方，下一条发出去时带上 */
    fun setReply(m: ChatMessage?) { replyTarget = m }

    /** 库里存的是相对路径，显示时再拼完整地址 */
    fun photoUrl(path: String): String = cloud?.photoUrl(path) ?: path

    /** 聊天图解密要用它；没就位时界面会显示占位而不是崩 */
    fun chatPhotoKey(): ByteArray? = chatKey

    /** 最近用过的热门表情包（点过就排到最前，方便下次一键再发） */
    var recentStickers by mutableStateOf(store.loadRecentStickers())
        private set

    fun markStickerUsed(id: String) {
        if (id.isBlank()) return
        store.pushRecentSticker(id)
        recentStickers = store.loadRecentStickers()
    }

    // —— 用户自己隐藏表情：单张 / 整类，存在本地，可逐个或一键恢复 ——

    private fun refreshHidden() {
        val (ids, cats) = store.loadHiddenStickers()
        hiddenStickerIds = ids
        hiddenStickerCats = cats
    }

    fun isStickerHidden(s: HotSticker): Boolean = s.id in hiddenStickerIds || s.cat in hiddenStickerCats

    fun hideSticker(s: HotSticker) {
        if (s.id in hiddenStickerIds) return
        store.saveHiddenStickers(hiddenStickerIds + s.id, hiddenStickerCats)
        refreshHidden()
        showBanner(Banner(++bannerSeq, "已隐藏这张表情", "「${s.title}」不会再出现，可在「已隐藏」里恢复", Tokens.InkSoft, Glyph.Close))
    }

    fun hideStickerCategory(cat: String) {
        if (cat.isBlank() || cat in hiddenStickerCats) return
        val n = StickerHub.get(getApplication()).hot.count { it.cat == cat }
        store.saveHiddenStickers(hiddenStickerIds, hiddenStickerCats + cat)
        refreshHidden()
        showBanner(Banner(++bannerSeq, "已隐藏「$cat」整类", "这类 $n 张表情都不会再出现，可在「已隐藏」里恢复", Tokens.InkSoft, Glyph.Close))
    }

    fun unhideSticker(id: String) {
        store.saveHiddenStickers(hiddenStickerIds - id, hiddenStickerCats)
        refreshHidden()
    }

    fun unhideStickerCategory(cat: String) {
        store.saveHiddenStickers(hiddenStickerIds, hiddenStickerCats - cat)
        refreshHidden()
    }

    fun unhideAllStickers() {
        store.saveHiddenStickers(emptySet(), emptySet())
        refreshHidden()
    }

    // —— 在线搜索（meme.smyhub.com）：点图发送 / 收藏到本地 / 存相册 ——

    /** 在线表情点图发送：先联网下载字节，再走表情包加密图片通道 */
    fun sendOnlineSticker(hit: OnlineHit) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val bytes = withContext(kotlinx.coroutines.Dispatchers.IO) { OnlineStickers.imageBytes(ctx, hit.item.url) }
            if (bytes == null || bytes.isEmpty()) {
                showBanner(Banner(++bannerSeq, "在线表情没下载下来", "检查网络后再试一次", Tokens.Red, Glyph.Close))
                return@launch
            }
            sendStickerImage(bytes, "在线·${hit.cat}".take(24))
        }
    }

    /** 在线表情收藏：首次收藏把图片下到私有目录，之后离线也能在「收藏」里直接发 */
    fun toggleOnlineFavorite(hit: OnlineHit) {
        val key = "online:${hit.item.path}"
        if (favoriteStickers.any { it.key == key }) {
            removeFavorite(key)
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val bytes = withContext(kotlinx.coroutines.Dispatchers.IO) { OnlineStickers.imageBytes(ctx, hit.item.url) }
            if (bytes == null || bytes.isEmpty()) {
                showBanner(Banner(++bannerSeq, "收藏失败", "在线表情没下载下来，检查网络后再试", Tokens.Red, Glyph.Close))
                return@launch
            }
            val ext = when (StickerSaver.mimeOfBytes(bytes)) {
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> "jpg"
            }
            val rec = store.addFileFavorite(key, "在线·${hit.cat}", bytes, ext)
            refreshFavorites()
            if (rec != null) {
                showBanner(Banner(++bannerSeq, "已收藏这张在线表情", "下次在「收藏」里点一下就能发，离线也有", Tokens.Tomato, Glyph.Star))
            } else {
                showBanner(Banner(++bannerSeq, "收藏失败", "本机存储写不进去，检查一下空间", Tokens.Red, Glyph.Close))
            }
        }
    }

    // —— 表情收藏夹：热门库 / DIY 合成 / 聊天里的表情包都能收，下次在面板「收藏」里直接用 ——

    private fun refreshFavorites() {
        val ctx = getApplication<Application>()
        val hub = StickerHub.get(ctx)
        favoriteStickers = store.loadFavorites().mapNotNull { hub.favSticker(ctx, it) }
    }

    fun isFavorite(key: String): Boolean = favoriteStickers.any { it.key == key }

    /** 热门表情：点 ♥ 收藏 / 再点取消 */
    fun toggleHotFavorite(s: com.cheffoodie.app.data.HotSticker) {
        val key = "hot:${s.id}"
        if (favoriteStickers.any { it.key == key }) {
            store.removeFavorite(key)
            refreshFavorites()
            showBanner(Banner(++bannerSeq, "已取消收藏", "「${s.title}」从收藏夹移出了", Tokens.InkSoft, Glyph.Close))
            return
        }
        store.addHotFavorite(s.id, s.title)
        refreshFavorites()
        showBanner(Banner(++bannerSeq, "已收藏", "下次打开表情面板，点「收藏」就能直接发", Tokens.Tomato, Glyph.Star))
    }

    fun removeFavorite(key: String) {
        store.removeFavorite(key)
        refreshFavorites()
        showBanner(Banner(++bannerSeq, "已取消收藏", "随时可以在表情库重新收藏", Tokens.InkSoft, Glyph.Close))
    }

    /** 每个 DIY 组合一个稳定 key：同一模板 + 同一句话只占一条收藏 */
    fun diyFavoriteKey(tplId: String, text: String): String = "diy:$tplId|${text.trim()}"

    /** 合成表情：点 ♥ 时若还没收藏，先把成品渲染成 JPEG 落到私有目录，再记进收藏夹 */
    fun toggleDiyFavorite(tpl: DiyTemplate, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val key = diyFavoriteKey(tpl.id, clean)
        if (favoriteStickers.any { it.key == key }) {
            removeFavorite(key)
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val res = withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching { StickerMaker.render(ctx, tpl, clean) }.getOrNull()
            }
            if (res == null) {
                showBanner(Banner(++bannerSeq, "没收藏成功", "这张表情没合成出来，再点一次试试", Tokens.Red, Glyph.Close))
                return@launch
            }
            val rec = store.addFileFavorite(key, "${tpl.name}·${clean.take(12)}", res.jpeg, "jpg")
            refreshFavorites()
            if (rec != null) {
                showBanner(Banner(++bannerSeq, "已收藏这张合成表情", "下次在「收藏」里点一下就能发", Tokens.Tomato, Glyph.Star))
            } else {
                showBanner(Banner(++bannerSeq, "没收藏成功", "本机存储写不进去，检查一下空间", Tokens.Red, Glyph.Close))
            }
        }
    }

    /** 聊天里的表情包消息（含别人发的 DIY）：下载解密后收进收藏夹；已收藏则取消 */
    fun toggleChatStickerFavorite(msg: ChatMessage) {
        val path = msg.photo ?: return
        val key = "chat:$path"
        if (favoriteStickers.any { it.key == key }) {
            removeFavorite(key)
            return
        }
        val url = photoUrl(path)
        val code = kitchen.code
        val pwdKey = chatPhotoKey()
        viewModelScope.launch {
            val bytes = withContext(kotlinx.coroutines.Dispatchers.IO) {
                StickerSaver.fetchChatPhotoBytes(url, pwdKey, code)
            }
            if (bytes == null || bytes.isEmpty()) {
                showBanner(Banner(++bannerSeq, "收藏失败", "这张表情包没下载下来，检查网络后再试", Tokens.Red, Glyph.Close))
                return@launch
            }
            val ext = when (StickerSaver.mimeOfBytes(bytes)) {
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> "jpg"
            }
            val label = msg.stickerLabel.ifBlank { "表情包" }
            val rec = store.addFileFavorite(key, label, bytes, ext)
            refreshFavorites()
            if (rec != null) {
                showBanner(Banner(++bannerSeq, "已收藏这张表情包", "下次在表情面板点「收藏」就能直接发", Tokens.Tomato, Glyph.Star))
            } else {
                showBanner(Banner(++bannerSeq, "收藏失败", "本机存储写不进去，检查一下空间", Tokens.Red, Glyph.Close))
            }
        }
    }

    /** 保存图片 / 表情包到系统相册后的统一提示 */
    fun notifySaved(ok: Boolean) {
        if (ok) {
            showBanner(Banner(++bannerSeq, "已保存到相册", "Pictures/ChefFoodie，在系统相册里能看到", Tokens.Green, Glyph.Check))
        } else {
            showBanner(Banner(++bannerSeq, "没保存成功", "需要存储权限或本机空间不足，检查后再试", Tokens.Red, Glyph.Close))
        }
    }

    private fun previewOf(m: ChatMessage): String = when {
        m.isStickerImage -> "［表情包］"
        m.isImage -> "［图片］"
        m.isNudge -> "拍了拍"
        m.isSticker -> "［表情］"
        else -> m.text.take(40)
    }

    private fun replyOf(): ChatReply? = replyTarget?.let { m ->
        ChatReply(id = m.id, from = m.from, preview = previewOf(m))
    }

    fun sendText(text: String) {
        val t = text.trim()
        if (t.isBlank()) return
        val r = replyOf()
        replyTarget = null
        enqueue(ChatMessage(from = myName, kind = "text", text = t, reply = r))
    }

    /** 表情包：整条就是一张大表情，和文字消息分开走 */
    fun sendSticker(sticker: String) {
        val r = replyOf()
        replyTarget = null
        enqueue(ChatMessage(from = myName, kind = "sticker", text = sticker, reply = r))
    }

    /** 拍一拍：不占正文，只有一行居中提示 */
    fun sendNudge() {
        if (kitchen.code.isBlank()) return
        enqueue(ChatMessage(from = myName, kind = "nudge", text = ""))
    }

    /**
     * 图片：先在本机落一条「上传中」的占位（有即时反馈），再压/加密/上传/发消息。
     * 之前是「先传后落消息」，一旦上传或建消息失败，界面上什么都没有，点重试也无从点起。
     */
    fun sendImage(bytes: ByteArray) = sendImageInternal(bytes, "")

    /**
     * 表情包（热门表情包 / DIY 合成）：走同一条图片消息通道（旧服务端也认），
     * 正文带 [STICKER_IMG_PREFIX] 标记，气泡里不套框直接贴出来。
     */
    fun sendStickerImage(bytes: ByteArray, label: String) =
        sendImageInternal(bytes, STICKER_IMG_PREFIX + label.take(24))

    /** 热门表情包在 assets 里：读原始字节后直接走发送流程 */
    fun sendStickerAsset(assetPath: String, label: String) {
        viewModelScope.launch {
            val bytes = withContext(kotlinx.coroutines.Dispatchers.IO) {
                StickerHub.get(getApplication()).assetBytes(assetPath)
            }
            if (bytes == null || bytes.isEmpty()) {
                showBanner(Banner(++bannerSeq, "这张表情包没找到", "换一张试试", Tokens.Red, Glyph.Close))
                return@launch
            }
            sendImageInternal(bytes, STICKER_IMG_PREFIX + label.take(24))
        }
    }

    private fun sendImageInternal(bytes: ByteArray, text: String) {
        val c = cloud
        if (c == null || kitchen.code.isBlank()) {
            showBanner(Banner(++bannerSeq, "还没连上云端", "图片需要联网才能发出去", Tokens.Red, Glyph.Close))
            return
        }
        val r = replyOf()
        replyTarget = null
        val m = ChatMessage(from = myName, kind = "image", text = text, photo = null, photoEnc = true, reply = r)
        pendingImages[m.id] = bytes
        store.savePendingPhoto(m.id, bytes)
        enqueue(m)
    }

    /** 从相册选一张：复制进私有目录 → 长边 960 / q75 压缩 → 加密上传 → 落一条图片消息 */
    fun sendImageFromUri(uri: android.net.Uri) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val path = store.importPhoto(uri) ?: return@launch
            val bytes = store.compressForUpload(path, maxSide = 960, quality = 75) ?: return@launch
            store.deletePhoto(path)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { sendImage(bytes) }
        }
    }

    /** 图片字节只在本机内存里留到发出去为止，重试才有东西可重传 */
    private val pendingImages = mutableMapOf<String, ByteArray>()

    /** 先本机落下（乐观），再加密推服务端；推失败标红，可重试 */
    private fun enqueue(m: ChatMessage) {
        rememberOwnName(m.from)
        val pending = m.copy(seq = 0L, state = "SENDING", at = System.currentTimeMillis())
        chat = (chat + pending).sortedBy { it.at }
        store.saveChat(kitchen.code, chat)
        pushChat(pending)
    }

    private fun markFailed(id: String) {
        chat = chat.map { if (it.id == id) it.copy(state = "FAILED") else it }
        store.saveChat(kitchen.code, chat)
    }

    private fun pushChat(pending: ChatMessage) {
        val c = cloud ?: return markFailed(pending.id)
        viewModelScope.launch {
            val code = kitchen.code
            val key = ensureChatKey()
            if (key == null) return@launch markFailed(pending.id)

            var msg = pending
            if (msg.isImage && msg.photo == null) {
                // 内存里没有就从磁盘捞：进程被杀过也能接着重试
                val bytes = pendingImages[pending.id] ?: store.pendingPhoto(pending.id)
                if (bytes == null) {
                    markFailed(pending.id)
                    showBanner(
                        Banner(++bannerSeq, "这张图没能留在本机", "重新从相册选一张发吧", Tokens.Red, Glyph.Close)
                    )
                    return@launch
                }
                val sealed = ChatCrypto.sealBytes(bytes, key, code) ?: return@launch markFailed(pending.id)
                val path = c.uploadChatPhoto(code, ChatCrypto.b64(sealed)) ?: return@launch markFailed(pending.id)
                msg = msg.copy(photo = path, photoEnc = true)
                // 图已经传上去了，把路径写回列表：重试时不必再传一遍
                chat = chat.map { if (it.id == pending.id) it.copy(photo = path, photoEnc = true) else it }
                store.saveChat(code, chat)
            }

            val enc = ChatCrypto.seal(payloadOf(msg), key, code) ?: return@launch markFailed(pending.id)
            val sent = c.sendChat(code, msg.copy(text = "", reply = null, enc = enc))
            if (sent == null) {
                markFailed(pending.id)
            } else {
                pendingImages.remove(pending.id)
                store.deletePendingPhoto(pending.id)
                // 服务端回的是密文，本机这份保持明文（界面、搜索都要用）
                chat = chat.map {
                    if (it.id == pending.id) msg.copy(seq = sent.seq, at = sent.at, state = "", enc = "") else it
                }.distinctBy { it.id }.sortedBy { it.at }
                if (sent.seq > serverChatSeq) serverChatSeq = sent.seq
                store.saveChat(code, chat)
            }
        }
    }

    fun retryChat(id: String) {
        // photo 为空且不是发送中 = 旧版本落盘的失败消息（没存 state），同样允许点一下重试
        val m = chat.firstOrNull {
            it.id == id && (it.state == "FAILED" || (it.isImage && it.photo == null && it.state.isEmpty()))
        } ?: return
        chat = chat.filterNot { it.id == id }
        store.saveChat(kitchen.code, chat)
        enqueue(m.copy(state = "", at = System.currentTimeMillis()))
    }

    // —— 口令 ——

    /**
     * 口令的统一口径：先去掉首尾空白，再做 NFKC。
     * 必须和服务端 hashPass() 完全一致 —— 之前「建的时候 trim 了、验的时候没 trim」，
     * 末尾多一个空格就永远提示口令不对，人卡在闸门里进不来。
     */
    private fun normPass(s: String): String =
        java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFKC)

    fun unlockKitchen(input: String, onResult: (Boolean, String) -> Unit) {
        val c = cloud
        val code = kitchen.code
        if (c == null || code.isBlank()) { onResult(false, "还没连上云端"); return }
        val p = normPass(input)
        if (p.isEmpty()) { onResult(false, "口令不能为空"); return }
        viewModelScope.launch {
            val r = c.openByPass(p)
            when {
                r.ok && r.code == code -> {
                    pass = p
                    passRejected = false
                    store.savePass(code, p)
                    // 换了口令就等于换了一把拆封的钥匙：本机缓存的聊天密钥要按新口令重拆一次
                    loadLocalChat()
                    refreshChat()
                    onResult(true, "")
                }
                r.ok -> onResult(false, "这句话对应的是另一间厨房")
                else -> onResult(false, r.error.ifBlank { "口令不对" })
            }
        }
    }

    fun changeKitchenPass(newPass: String, oldPass: String, onResult: (Boolean, String) -> Unit) {
        val c = cloud
        val code = kitchen.code
        if (c == null || code.isBlank()) { onResult(false, "还没连上云端"); return }
        val np = normPass(newPass)
        val op = normPass(oldPass)
        if (np.isEmpty()) { onResult(false, "口令不能为空"); return }
        if (np.codePointCount(0, np.length) > 20) { onResult(false, "口令最多 20 个字符"); return }
        viewModelScope.launch {
            // 改口令必须连带重包聊天密钥，所以先把钥匙拿到手：
            // 拿不到就别改 —— 否则对方用新口令进来会解不开这间房的历史。
            if (ensureChatKey() == null) {
                onResult(false, "聊天钥匙还没拿到（检查网络），先别改口令")
                return@launch
            }
            val res = c.setPassDetailed(code, np, op)
            if (res.ok) {
                // 先让指纹跟上新口令，再拿它去推新外壳；顺序反了会 401
                pass = np
                passRejected = false
                store.savePass(code, np)
                val rewrapped = rewrapChatKey(np)
                kitchen = kitchen.copy(hasPass = true)
                store.saveKitchen(kitchen)
                if (rewrapped) onResult(true, "")
                else onResult(false, "口令改了，但聊天钥匙没换成新壳，让对方用新口令重进一次再试")
            } else {
                onResult(false, res.error.ifBlank {
                    if (op.isBlank()) "设置失败，检查网络" else "原口令不对"
                })
            }
        }
    }

    // —— 额度 ——

    fun refreshUsage() {
        val c = cloud
        val code = kitchen.code
        if (c == null || code.isBlank() || usageLoading) return
        usageLoading = true
        viewModelScope.launch {
            try {
                usage = c.fetchUsage(code)
            } finally {
                usageLoading = false
            }
        }
    }

    // —— 备份包（加密 + 压缩） ——

    fun exportVaultTo(uri: android.net.Uri): Boolean {
        val ctx = getApplication<Application>()
        if (pass.isBlank() || kitchen.code.isBlank()) return false
        return runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { out ->
                store.exportVault(kitchen.code, pass, out)
            } ?: false
        }.getOrDefault(false)
    }

    fun importVaultFrom(uri: android.net.Uri): List<ChatMessage>? {
        val ctx = getApplication<Application>()
        val p = pass.ifBlank { return null }
        return runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { store.importVault(p, it) }
        }.getOrNull()
    }

    /** 恢复时按 id 合并，不覆盖本机已有的消息 */
    fun mergeImported(list: List<ChatMessage>): Int {
        if (list.isEmpty()) return 0
        val before = chat.map { it.id }.toSet()
        chat = (chat + list).distinctBy { it.id }.sortedBy { it.at }
        store.saveChat(kitchen.code, chat)
        return chat.count { it.id !in before }
    }

    private fun push(op: suspend (CloudClient, String) -> Boolean) {
        val c = cloud ?: return
        val code = kitchen.code
        if (code.isBlank()) return
        viewModelScope.launch { connected = op(c, code) }
    }

    /**
     * 菜单/食材这类「边改边看」的数据：日常模式即时推，
     * 开发模式先记账，等 syncNow() 一次推完。
     */
    private fun pushEdits(
        dishIds: Set<String> = emptySet(),
        pantry: Boolean = false,
        op: suspend (CloudClient, String) -> Boolean
    ) {
        if (devMode) {
            if (dishIds.isNotEmpty()) dirtyDishes = dirtyDishes + dishIds
            if (pantry) dirtyPantry = true
            return
        }
        push(op)
    }

    /**
     * 开发模式的「同步」：把本机的菜单、食材、厨房状态整包覆盖到云端。
     * 开发模式下照片也不自动传，这里顺手把本地图补传上去，再一次性提交。
     */
    fun syncNow() {
        if (syncing) return
        val c = cloud
        val code = kitchen.code
        if (c == null || code.isBlank()) {
            showBanner(
                Banner(++bannerSeq, "没连上云端", "先去「云端同步」里填一下服务器地址", Tokens.Red, Glyph.Close)
            )
            return
        }
        val pendingDishIds = dirtyDishes
        val pendingPantry = dirtyPantry
        viewModelScope.launch {
            syncing = true
            // 本地文件路径对别的手机没意义：开了照片上云就现传，没开就摘掉
            val prepared = dishes.map { d ->
                val p = d.photo
                if (p == null || p.startsWith("http")) {
                    d
                } else if (cloudPhotos) {
                    val bytes = store.compressForUpload(p)
                    val url = bytes?.let {
                        c.uploadPhoto(code, android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP))
                    }
                    d.copy(photo = url)
                } else {
                    d.copy(photo = null)
                }
            }
            if (prepared != dishes) {
                dishes = prepared
                store.saveDishes(dishes)
            }
            val ok = c.syncAll(code, kitchen, prepared, pantry)
            syncing = false
            if (ok) {
                dirtyDishes = dirtyDishes - pendingDishIds
                if (pendingPantry) dirtyPantry = false
                connected = true
                showBanner(
                    Banner(
                        ++bannerSeq,
                        "已同步到云端",
                        "${prepared.size} 道菜、${pantry.items.size} 样食材都上去了",
                        Tokens.Green,
                        Glyph.Check
                    )
                )
                Sound.play(Sound.Cue.CHIME, force = soundOn)
            } else {
                connected = false
                showBanner(
                    Banner(++bannerSeq, "同步失败", "网络或者云端地址有问题，改动还留在本机", Tokens.Red, Glyph.Close)
                )
            }
        }
    }

    private fun startPolling() {
        viewModelScope.launch {
            while (true) {
                delay(2000)
                if (kitchen.code.isNotBlank()) pollOnce()
            }
        }
    }

    private fun pollOnce() {
        val c = cloud ?: return
        val code = kitchen.code
        if (polling) return
        polling = true
        viewModelScope.launch {
            try {
                val (status, st) = c.pullDetailed(code, if (synced) lastRev else 0)
                if (st == null) {
                    // 404 才算「厨房没了」；断网、超时是 0，等下一次轮询自己恢复
                    if (status == 404) kitchenGone = true
                    // 401 = 本机记的口令被服务端拒了（对方换了口令，或本机的已经过期）
                    if (status == 401 && pass.isNotBlank()) passRejected = true
                    connected = false
                } else {
                    if (kitchenGone) kitchenGone = false
                    if (passRejected) passRejected = false
                    applyState(st, notify = synced)
                    lastRev = st.rev
                    synced = true
                    connected = true
                }
            } finally {
                polling = false
            }
        }
    }

    /** 服务端为准，但保留本地刚写入、尚未推送成功的条目 */
    private fun applyState(st: KitchenState, notify: Boolean) {
        // 开发模式下有攒着没同步的改动时，云端那份还是旧的，别拿它把本机改过的盖回去
        val stagedMenu = devMode && dirtyDishes.isNotEmpty()
        val stagedPantry = devMode && dirtyPantry

        if (!stagedMenu) {
            val serverDishIds = st.dishes.map { it.id }.toSet()
            val localById = dishes.associateBy { it.id }
            dishes = st.dishes.map { remote ->
                localById[remote.id]?.let { mergeDish(it, remote) } ?: remote
            } + dishes.filter { it.id !in serverDishIds }
        }

        // 另一端删掉的订单，这边也要跟着消失
        val removedOrders = st.events
            .filter { it.type == AppEvent.ORDER_DELETED }
            .mapNotNull { it.orderId }
            .toSet()
        if (removedOrders.isNotEmpty()) orders = orders.filterNot { it.id in removedOrders }

        val byId = st.orders.associateBy { it.id }
        val localIds = orders.map { it.id }.toSet()
        orders = (orders.map { local -> byId[local.id]?.let { mergeRemote(local, it) } ?: local } +
            st.orders.filter { it.id !in localIds })
            .sortedByDescending { it.createdAt }

        // 刚改完还没来得及推上去的食材，别被旧快照盖回去
        if (!stagedPantry) {
            if (st.pantry.updatedAt >= pantry.updatedAt) {
                pantry = st.pantry
            } else if (role == Role.CHEF && !devMode) {
                // 本地更新、云端还旧（比如换了服务器或推送失败过一次），补推一把
                val snapshot = pantry
                viewModelScope.launch {
                    cloud?.let { c -> connected = c.pushPantry(kitchen.code, snapshot) }
                }
            }
        }

        kitchen = kitchen.copy(
            chefName = st.kitchen.chefName,
            isOpen = st.kitchen.isOpen,
            // 服务端没明确回话时保持本机记忆：老服务端缺 hasPass 字段，
            // 照搬 false 会让「我的」页一直显示「口令还没设置」
            hasPass = st.hasPassOverride ?: kitchen.hasPass
        )
        store.saveDishes(dishes)
        store.saveOrders(orders)
        store.saveKitchen(kitchen)
        store.savePantry(pantry)

        // 聊天：只比对序号，内容走独立接口。
        // 有新消息就增量拉一次（哪怕不在聊天页）—— 否则首页红点永远不亮。
        // 这里只负责触发，不提前推进 serverChatSeq：拉取成功才推进，失败了 2 秒后的轮询会再试，
        // 避免「轮询说有新消息 → 拉取刚好失败/撞上正在拉 → 游标却被吞掉 → 界面一直看不到」。
        if (st.chatSeq > serverChatSeq) refreshChat()
        cookStates = st.cook
        // 成绩榜跟着轮询走：谁破了纪录，这边两秒内就能看到（以服务端为准，不做本机时间戳过滤）
        arcadeBoard = st.arcade
        // 求助条同理：我发出去的那条一旦被点头，这一两秒内就知道能复活了
        assist = st.assist
        val asked = st.assist
        if (myAssist == "wait" && asked != null && !asked.waiting &&
            (asked.from == myName || ownNames.contains(asked.from))
        ) {
            myAssist = asked.status
        }

        if (notify) {
            st.events.forEach { e ->
                when (e.type) {
                    AppEvent.NEW_ORDER -> e.orderId?.let { onRemoteNewOrder(it) }
                    AppEvent.ACCEPTED -> e.orderId?.let { onRemoteAccepted(it) }
                    AppEvent.REJECTED -> e.orderId?.let { onRemoteRejected(it) }
                    AppEvent.DONE -> e.orderId?.let { onRemoteDone(it) }
                    AppEvent.REVIEWED -> e.orderId?.let { onRemoteReviewed(it) }
                    AppEvent.PANTRY_CHANGED -> onRemotePantryChanged()
                    AppEvent.PANTRY_PING -> onRemotePantryPing()
                }
            }
        }
    }

    /** 服务端为准，但本地刚提交、还没推上去的评价不能被旧快照抹掉 */
    private fun mergeRemote(local: Order, remote: Order): Order =
        if (remote.reviewedAt == null && local.reviewedAt != null) {
            remote.copy(stars = local.stars, reviewText = local.reviewText, reviewedAt = local.reviewedAt)
        } else remote

    /** 云端没有可用照片时，别把厨师自己刚选的本地图抹掉 */
    private fun mergeDish(local: Dish, remote: Dish): Dish {
        val lp = local.photo
        val rp = remote.photo
        val localUsable = lp != null && !lp.startsWith("http")
        val remoteUsable = rp != null && (rp.startsWith("http") || rp.startsWith("/data/"))
        return if (localUsable && !remoteUsable) remote.copy(photo = lp) else remote
    }

    /** 开张时先给一份像样的食材清单，厨师照着删改比从空开始快 */
    private fun seedPantry(): List<Ingredient> {
        val now = System.currentTimeMillis()
        return listOf(
            Ingredient(name = "五花肉", note = "冷冻层还有一块", updatedAt = now),
            Ingredient(name = "番茄", stock = Stock.LOW, note = "只剩 3 个", updatedAt = now),
            Ingredient(name = "意大利面", note = "开封了，记得封口", updatedAt = now),
            Ingredient(name = "土豆", note = "一麻袋，随便用", updatedAt = now),
            Ingredient(name = "牛腩", note = "两斤，够炖一锅", updatedAt = now),
            Ingredient(name = "青菜", stock = Stock.OUT, note = "今天没买", updatedAt = now),
            Ingredient(name = "鸡蛋", note = "八个", updatedAt = now),
            Ingredient(name = "泡面", stock = Stock.LOW, note = "剩两包", updatedAt = now)
        )
    }

    private fun seedDishes(): List<Dish> = listOf(
        Dish(name = "秘制红烧肉", price = 18.0, category = "硬菜", desc = "五花三层，冰糖炒色，小火慢煨 90 分钟，肥而不腻。", minutes = 40, art = 2),
        Dish(name = "番茄肉酱意面", price = 12.0, category = "主食", desc = "新鲜番茄熬的肉酱，挂面弹牙，撒帕玛森芝士。", minutes = 18, art = 0),
        Dish(name = "冰镇珍珠奶茶", price = 5.0, category = "饮品", desc = "锡兰红茶现煮，黑糖珍珠，冰到手心发凉。", minutes = 5, art = 7),
        Dish(name = "酸辣土豆丝", price = 7.0, category = "小菜", desc = "手切成丝，清水泡掉淀粉，大火三十秒，脆得响。", minutes = 12, art = 9),
        Dish(name = "黄焖土豆", price = 10.0, category = "硬菜", desc = "土豆煎到起壳再焖，酱汁收得浓，拌饭一绝。", minutes = 25, art = 10),
        Dish(name = "红烧牛腩", price = 22.0, category = "硬菜", desc = "牛腩焯水去腥，八角桂皮慢炖两小时，筷子一夹就断。", minutes = 60, art = 11),
        Dish(name = "土豆牛腩", price = 20.0, category = "硬菜", desc = "牛腩的汤全喂给了土豆，土豆比肉还抢手。", minutes = 55, art = 12),
        Dish(name = "豪华泡面", price = 7.0, category = "主食", desc = "面饼加蛋加火腿，汤底重新调过，深夜的救命菜。", minutes = 8, art = 13),
        Dish(name = "蒜蓉炒青菜", price = 6.0, category = "小菜", desc = "当天的菜心，蒜末爆香，只放盐，脆绿不出水。", minutes = 8, art = 14),
        // —— 四川家常（art 15 起对应 DishArt 里的川菜插画） ——
        Dish(name = "麻婆豆腐", price = 12.0, category = "小菜", desc = "牛肉末炒香，郫县豆瓣熬出红油，花椒面起锅前才撒，麻在后半段。", minutes = 12, art = 15),
        Dish(name = "回锅肉", price = 20.0, category = "硬菜", desc = "二刀肉煮到七分熟，切薄片煸成灯盏窝，配蒜苗和豆瓣。", minutes = 20, art = 16),
        Dish(name = "宫保鸡丁", price = 18.0, category = "硬菜", desc = "鸡腿肉切丁，干辣椒炝香，糖醋汁收得亮，花生米最后下。", minutes = 15, art = 17),
        Dish(name = "水煮肉片", price = 24.0, category = "硬菜", desc = "里脊片薄，豆芽垫底，热油泼辣椒面，端上桌还在响。", minutes = 25, art = 18),
        Dish(name = "鱼香肉丝", price = 16.0, category = "小菜", desc = "泡椒姜蒜糖醋调鱼香汁，肉丝木耳笋丝一起滑，最下饭。", minutes = 15, art = 19),
        Dish(name = "夫妻肺片", price = 22.0, category = "凉菜", desc = "牛肉牛杂卤透切薄片，红油花椒面加花生碎，越嚼越香。", minutes = 10, art = 20),
        Dish(name = "口水鸡", price = 18.0, category = "凉菜", desc = "整鸡浸熟过冰水，皮脆肉嫩，红油浇上去，光看就流口水。", minutes = 15, art = 21),
        Dish(name = "酸菜鱼", price = 28.0, category = "硬菜", desc = "草鱼片薄，泡酸菜炒香熬汤，金汤微酸，鱼片只需烫十秒。", minutes = 30, art = 22),
        Dish(name = "毛血旺", price = 26.0, category = "硬菜", desc = "鸭血毛肚黄喉一锅煮，红油厚汤，麻辣得实在。", minutes = 35, art = 23),
        Dish(name = "干煸四季豆", price = 12.0, category = "小菜", desc = "四季豆煸到起皱，肉末干辣椒一起炒，焦香带脆。", minutes = 12, art = 24),
        Dish(name = "蒜泥白肉", price = 16.0, category = "凉菜", desc = "后腿肉煮透切大薄片，蒜泥红油调汁淋上去，配黄瓜解腻。", minutes = 15, art = 25),
        Dish(name = "粉蒸肉", price = 20.0, category = "硬菜", desc = "五花裹米粉，南瓜垫底，蒸到筷子一夹就散。", minutes = 40, art = 26),
        Dish(name = "辣子鸡", price = 24.0, category = "硬菜", desc = "鸡块炸两遍，干辣椒花椒炒到满屋呛，辣椒里找鸡才香。", minutes = 25, art = 27),
        Dish(name = "藤椒鸡", price = 20.0, category = "凉菜", desc = "青花椒出麻香，鸡片浸在清汤里，麻得清爽不燥。", minutes = 20, art = 28),
        Dish(name = "豆花", price = 8.0, category = "小菜", desc = "胆水点的嫩豆花，配一碟红油蘸水，一勺一勺舀着吃。", minutes = 10, art = 29),
        Dish(name = "担担面", price = 10.0, category = "主食", desc = "细面断生，肉臊炒酥，红油芝麻酱打底，拌开就香。", minutes = 8, art = 30),
        Dish(name = "红油抄手", price = 12.0, category = "主食", desc = "薄皮包肉馅，红油蒜水铺底，一口一个。", minutes = 12, art = 31),
        Dish(name = "泡椒凤爪", price = 10.0, category = "凉菜", desc = "凤爪煮断生泡进泡椒水，冰镇两小时，越啃越上头。", minutes = 5, art = 32),
        Dish(name = "咸烧白", price = 20.0, category = "硬菜", desc = "五花肉炸皮上色，芽菜垫碗倒扣蒸，咸香化渣。", minutes = 45, art = 33),
        Dish(name = "四川泡菜", price = 6.0, category = "小菜", desc = "泡萝卜豇豆红椒，盐水养着，酸脆解腻。", minutes = 5, art = 34)
    )

    /**
     * 老版本按旧价建过菜单的，这里做一次性迁移：
     * 只改「名字对得上、价格也还是旧价」的那几条，厨师自己调过的价一律不动。
     */
    private fun migratePrices() {
        if (store.menuVersion >= PRICE_VERSION) return
        val oldToNew = mapOf(
            "秘制红烧肉" to (38.0 to 18.0),
            "番茄肉酱意面" to (26.0 to 12.0),
            "冰镇珍珠奶茶" to (12.0 to 5.0),
            "酸辣土豆丝" to (16.0 to 7.0),
            "黄焖土豆" to (22.0 to 10.0),
            "红烧牛腩" to (46.0 to 22.0),
            "土豆牛腩" to (42.0 to 20.0),
            "豪华泡面" to (15.0 to 7.0),
            "蒜蓉炒青菜" to (14.0 to 6.0)
        )
        val changed = dishes.mapNotNull { d ->
            val pair = oldToNew[d.name] ?: return@mapNotNull null
            if (d.price != pair.first) null else d.copy(price = pair.second)
        }
        if (changed.isNotEmpty()) {
            val byId = changed.associateBy { it.id }
            dishes = dishes.map { byId[it.id] ?: it }
            store.saveDishes(dishes)
            pushEdits(dishIds = byId.keys) { c, k -> changed.all { c.pushDish(k, it) } }
        }
        store.menuVersion = PRICE_VERSION
    }

    /**
     * 川菜扩容：老厨房也补齐这批四川家常菜。
     * 按菜名判重 —— 厨师自己加过同名的就不补；已有菜的价格、描述一个都不动。
     */
    private fun migrateSichuan() {
        if (store.menuVersion >= SICHUAN_VERSION) return
        // 吃货那端没有菜单，别让它把版本号占掉，否则切回厨神就再也不会补了
        if (role != Role.CHEF || dishes.isEmpty()) return
        val have = dishes.map { it.name }.toSet()
        val add = seedDishes().filter { it.art >= SICHUAN_ART_FROM && it.name !in have }
        if (add.isNotEmpty()) {
            dishes = dishes + add
            store.saveDishes(dishes)
            if (kitchen.code.isNotBlank()) {
                pushEdits(dishIds = add.map { it.id }.toSet()) { c, k -> add.all { c.pushDish(k, it) } }
            }
        }
        store.menuVersion = SICHUAN_VERSION
    }

    // 让购物车数量变化时刷新派生状态的观察点
    fun cartQtyOf(id: String): Int = cart.firstOrNull { it.dish.id == id }?.qty ?: 0
}
