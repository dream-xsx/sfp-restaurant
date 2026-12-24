# sfp餐馆（SFP Restaurant）

一个「一个做饭、一个点单」的小餐馆 App。同一台手机上可以切角色自娱自乐，两台手机连上同一个云端厨房后就是真的在互相点菜。

Android 端 Kotlin + Jetpack Compose，服务端是零依赖的单文件 Node 服务。界面与图标全部手写 Canvas 绘制，仅聊天表情包与 DIY 模板内置了一批精选图片素材（在 `app/src/main/assets/stickers/`，离线可用）。

<p align="center">
  <img src="screenshots/app_rolepick_sfp.png" width="240" alt="角色选择">
  <img src="screenshots/app_menu_newprice.png" width="240" alt="菜单">
  <img src="screenshots/app_pantry_chef.png" width="240" alt="食材清单">
</p>

## 功能

**两个角色**

- 厨神：维护菜单（名称、价格、描述、配图、耗时）、接单/拒单、出餐、看评价与今日流水
- 吃货：看菜单点菜、加购物车、写整单备注与逐项备注、追踪订单进度、吃完打分

**点单链路**

- 吃货下单 → 厨神收到推送（横幅 + 提示音）→ 接单或说明理由拒单 → 出餐 → 吃货收到「出餐啦」
- 订单卡片显示三阶段进度条，每一道菜的单独要求（「多放芝士」「两个人的量，少放盐」）会一并送到厨神眼前
- 菜单外的菜也能点：报菜名、出价、写要求，直接进购物车

**评价**

- 订单出餐后可以打 1–5 星，快捷标签随星级切换（4–5 星是「很好吃 / 分量足 / 下次还点」，1–3 星是「有点咸 / 凉了 / 等太久」），可再补一句 60 字以内的话
- 厨神端订单卡直接显示星级与评语，首页汇总平均分与最新一条评价

**今天的食材**

- 厨神维护当前有什么料，三档库存（充足 / 不多了 / 没了），可加备注（「只剩 3 个」「刚买回来一把」）
- 吃货只读，可以一键提醒厨神更新；厨神收到「吃货在催食材」，首页卡片亮红点
- 双方都能看到「谁 · 什么时候更新的」，吃货催过之后也会显示自己催的时间

**聊天表情包（参考微信）**

- 输入框旁的表情按钮打开底部面板，顶部两个页签：`表情` / `表情包`；`表情包` 下再分 `全部表情` / `合成表情` / `收藏`
- `全部表情`：内置 **3637 张**网络热门表情包、67 个分类（离线 assets，转 webp 约 17.6MB）。来源为 `zhaoolee/ChineseBQB`、本地 `参考表情包/pic_DS`（手工归类 223 张）、`meme.smyhub.com` 在线图库（按分类回补 31 个主题共 1292 张），以及熊猫头（`panda_emoji_mod`、`panda-meme-workshop`、`pandaman`、金馆长熊猫、熊猫人）、线条小狗（`willow-god/owo` 首帧）、猫猫（哈基米/猫猫虫/小豆泥/建模经济猫/neki猫/happycat 等）、贱贱表情（贴吧黄脸/酷安/闲鱼白嫖/兄弟你好香/抽象等）、搞笑（抹茶旦旦/奶龙 等）、打工人（程序员/互联网厂/AI）、企鹅（高雅人士）等。V3.3 已去掉 奥特曼、柯南、美少女战士、猫眼三姐妹、阿库娅、女神异闻录、伍六七、鬼灭之刃、巨人；V3.4 再去掉 游乐王子、超级英雄、黑袍纠察队、影之刃，已删的 74 张 `panda_emoji_mod` 动物动作熊猫头不再补充，保留的 486 张经典斗图/带字短词/文字配字/金馆长熊猫继续扩充。**5 列纯图紧凑网格**（V3.5 起去掉卡片下方文字说明，卡片只留图片与圆角底，一屏约露 2~3 行；`面板高 380dp`），**下滑自动加载更多**，顶部「最近使用」；搜索框边输边搜，空搜索时给 26 个热搜词（含贱贱/熊猫头/狗狗/修勾/坏笑/得意）
- 智能搜索：40 个意图 + 四千多个常用词/近义/网络梗的大词表（含贱贱、欠揍、坏笑、挑衅、阴险、抠鼻、略略略、狗狗、修勾、狗头、熊猫头、线条小狗、哈基米、cheems、抹茶旦旦、猫猫虫、小豆泥、企鹅、程序员、打工人等），按「标题/类目精确命中 > 标签/类目 > 意图近义扩展 > 二元组重叠」分层打分；直接命中不够时自动用**语义相邻意图 → 单字重叠 → 热门兜底**补齐，所以常见词基本都有结果（离线批量验证 769 个常见词 + 67 个新词均 0 空结果，平均约 5ms）；结果缩略图上标出命中原因
- **在线搜索表情包**：搜本地结果页右上角「在线搜 ›」或空结果页的「在线搜『词』」，联网检索 `meme.smyhub.com` 公开图库（50 个分类 2600+ 张，按分类名/标签/搜索意图打分），5 列纯图网格带「在线」角标；点图下载后直接发出，**长按**可「收藏」（落盘后可离线发）或「保存到相册」；清单缓存 24 小时、图片内存 LRU 12MB + 磁盘缓存；失败/无网有重试；「‹ 返回本地结果」随时切回
- **长按菜单（收藏 / 保存 / 隐藏）**：卡片上不再常驻 `♡` / `↓` 小按钮；**长按任意表情**才弹出菜单——热门/搜索结果：「收藏（或取消收藏）」「保存到相册」「不显示这张」「不显示『某类』整类」；在线结果：「收藏（或取消收藏）」「保存到相册」；合成结果：「收藏（或取消收藏）」「保存到相册」；收藏页：「取消收藏」「保存到相册」。隐藏后不再出现在全部表情、搜索结果、最近使用和收藏里；面板顶部出现「已隐藏 N 张 · M 类 / 管理 / 恢复 ›」，点开可逐张/逐类恢复或「全部恢复」，重启后保留（`hidden_stickers_v1`）
- `合成表情`（DIY）：去掉原来全部程序化颜色卡片/气泡/印章/emoji 模板，**统一为「表情图 + 文字」的经典表情包做法，共 61 套模板**：26 张既有图片模板（举牌、龙图、按钮等）+ 35 套字幕模板（18 张底图：熊猫头害羞/发火/菜到抠脚/坏笑/欠揍/困了晚安/躺平/别叫我/被窝等、贱贱鱼、白猫/橘猫、柴犬、仓鼠；风格含顶底白字黑描边、居中黄字黑描边、黄字红描边、半透明黑底字幕条、极简白字；`slots` 两槽按标点/空格拆上下句、长句自动缩放换行）；**5 列纯图预览**（不显示模板名，选中后底部操作条显示「已选：xxx」）**下滑自动加载更多**，支持「换一批」换顺序、点选后发送
- 收藏夹：热门 / 在线 / DIY 成品均通过**长按 →「收藏」**（或「取消收藏」），聊天里长按表情包也能收藏；「收藏」页签为 5 列纯图，点图直接发、长按可取消收藏或保存，重启后还在
- 保存到本地：热门卡 / 在线卡 / DIY 卡 / 收藏卡**长按 →「保存到相册」**、聊天里长按图片或表情包选「保存到本地」、全屏看图底部按钮，都会存到系统相册 `Pictures/ChefFoodie`（Android 10+ 走 MediaStore 不需要权限，7~9 首次保存时申请存储权限）
- 键盘不遮挡最近消息：监听输入法弹出并在布局稳定后把消息列表滚到最底；键盘弹出时点表情按钮会先收起键盘再开面板；面板里搜索/合成输入唤起键盘时消息列表让位（与微信一致）
- 表情包沿用加密图片消息通道发送（`kind=image` + 正文前缀 `[表情包]` 区分），旧服务端与旧版本客户端都能正常收发；聊天页里不套气泡、直接显示为贴纸，长按可引用/拍一拍/保存/收藏/重试（失败状态落盘，重启后仍可点重试）

**开发模式彩蛋**

- 设置里打开「开发模式」后，才会出现「菜品照片上传云端」开关。打开后从相册选图，压缩到长边 900 / JPEG 82 上传，两台手机看到同一张图；关掉则回落到内置插画

## 技术栈

| 层 | 选型 |
|---|---|
| UI | Jetpack Compose（Material 3）、自绘 `Canvas` 插画、自绘图标 |
| 状态 | 单 `AppViewModel` + `mutableStateOf`，单向数据流 |
| 本地 | `SharedPreferences` + 私有目录 JSON 文件 |
| 网络 | `HttpURLConnection` + `org.json`，零第三方库 |
| 服务端 | Node.js 原生 `http`，JSON 文件持久化，零依赖 |
| 构建 | AGP 9.0.1 / Kotlin 2.3.20 / Compose BOM 2026.03.01，compileSdk 36，minSdk 24 |

同步策略：服务端是唯一真相，客户端先乐观更新，再靠 2 秒轮询的 `rev` + `events` 增量把状态校正回来。没有 WebSocket，够用且省电。

## 目录结构

```
app/src/main/java/com/cheffoodie/app/
├── AppViewModel.kt        路由、状态、同步、业务动作（约 900 行，全部在这）
├── MainActivity.kt
├── data/
│   ├── Models.kt          Dish / Order / OrderItem / Pantry / 事件，JSON 手写序列化
│   ├── LocalStore.kt      本地持久化、图片压缩、开关
│   ├── CloudClient.kt     云端 HTTP 客户端
│   └── Sound.kt           ToneGenerator 合成的提示音
└── ui/
    ├── AppRoot.kt         路由分发 + 底部导航 + 浮层
    ├── RolePickScreen.kt  选角色 / 建厨房 / 加入厨房
    ├── ChefHome.kt        厨神首页（流水、评分、食材入口）
    ├── ChefDish.kt        菜单管理
    ├── ChefOrders.kt      接单 / 制作 / 已结束
    ├── FoodieScreens.kt   菜单、详情、确认、订单、评价
    ├── PantryScreen.kt    今天的食材（两端共用）
    ├── DishArt.kt         9 道菜 + 15 张 Canvas 插画
    └── Components.kt      卡片、按钮、输入框、底部浮层等公共件
server/
├── server.js              单文件服务：厨房、菜品、订单、评价、食材、图片
└── package.json
```

## 本地跑起来

**1. 起服务端**（需要 Node 16+，不用 `npm install`）

```bash
cd server
node server.js          # 默认 3000 端口
# 或指定端口与数据目录
PORT=8080 DATA_DIR=./data node server.js
```

健康检查：`curl http://127.0.0.1:8080/api/health`

**2. 配云端地址**

复制模板并填自己的地址：

```bash
cp local.properties.example local.properties
```

```properties
sdk.dir=/path/to/Android/Sdk
# 自己部署的实例；本地调试可填 http://10.0.2.2:3000（模拟器访问宿主机）
cloud.server=http://10.0.2.2:3000
```

`local.properties` 已在 `.gitignore` 里，不会被提交。留空也能编译，只是装好后要到 App 的「我的 → 云端厨房地址」里手填。

**3. 编译安装**

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

**4. 打签名包**（可选）

仓库里不带任何密钥。要出 release 包，自己生成一个签名库并把口令写进 `local.properties`：

```bash
keytool -genkey -v -keystore keystore/my.jks -keyalg RSA -keysize 2048 \
        -validity 10000 -alias mykey
```

```properties
keystore.file=keystore/my.jks
keystore.storePassword=***
keystore.keyAlias=mykey
keystore.keyPassword=***
```

没有签名配置时，`assembleRelease` 会输出未签名包，不会报错。也支持同名环境变量（`CLOUD_SERVER`、`KEYSTORE_FILE`、`KEYSTORE_STORE_PASSWORD`…）方便 CI。

## 接口速览

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/health` | 健康检查 |
| POST | `/api/kitchen` | 建厨房（返回 6 位厨房码） |
| GET | `/api/kitchen/:code?since=<rev>` | 拉全量状态 + 增量事件 |
| POST | `/api/kitchen/:code/dish` | 新增/更新菜品 |
| POST | `/api/kitchen/:code/order` | 下单 |
| POST | `/api/kitchen/:code/order/:id/accept｜reject｜done｜review` | 接单 / 拒单 / 出餐 / 评价 |
| POST | `/api/kitchen/:code/pantry` | 厨神更新食材清单 |
| POST | `/api/kitchen/:code/pantry/ping` | 吃货提醒更新食材 |
| POST | `/api/kitchen/:code/photo` | 上传菜品照片（base64，≤1.2 MB） |
| GET | `/api/photos/:name` | 读取菜品照片 |

> 如果你用带访问校验的托管平台部署，接口需要带自己的鉴权参数；本项目客户端支持在服务地址后追加 `?sharecode=xxx` 之类的查询串，会原样带到每个请求上。

## 关于开源

仓库里**没有任何云端账号信息**：部署地址、分享码、签名密钥、云服务数据都不在版本库里，全部通过 `local.properties` 或环境变量注入。想跑双机同步，请部署自己的实例并在设置里填自己的地址。

## 已知限制

- 轮询间隔固定 2 秒，没有做长连接；人多了会浪费请求
- 服务端用 JSON 文件存全量数据，适合小规模自用，不适合并发写入
- 订单状态机是单向的（待接单 → 制作中 → 已出餐），暂不支持撤销
- 只做了浅色主题

## License

MIT，见 [LICENSE](LICENSE)。
