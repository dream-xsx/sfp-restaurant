# 表情合成引擎（MVP）说明

> 对应 `修改.txt` 2026-12-24 的表情包需求：合成引擎 MVP、风格系统、热门入口数据、模板导入脚本（指令 A）、热门候选脚本（指令 B）。
> 范围外（明确不做）：GIF 逐帧合成、云端模板库、AI 配字、在线商店、自动爬取 trending API。

## 1. 资源与数据

| 路径 | 内容 |
| --- | --- |
| `app/src/main/assets/styles/*.json` | 5 个风格预设，每个文件一个 preset，引擎启动时扫描加载（不写死） |
| `app/src/main/assets/templates/*.template.json` | **857 套图库模板 / 42 个分类**（由指令 A 批量导入，每套一个 JSON） |
| `app/src/main/assets/templates/img/*.webp` | 857 张模板底图（约 12 MB） |
| `app/src/main/assets/stickers/hot_pack.json` | 热门模板包：`updatedAt: 2026-12-24`，**56 条** `{templateId,label,tags}`（覆盖 20+ 个分类） |
| `app/src/main/assets/stickers/templates.json` + `tpl/` | 原有 27 套「表情图 + 字幕」精选模板（V3.6，继续保留） |
| `scripts/import_templates.py` | 指令 A：模板导入脚本（幂等） |
| `scripts/propose_hot.py` | 指令 B：热门候选提案脚本（只读，不改 hot_pack） |
| `scripts/candidate_hot.json` | 指令 B 产出的 20 条候选（人工确认后再合并到 hot_pack） |

### 风格预设（`assets/styles/`）

| id | 名称 | 效果 |
| --- | --- | --- |
| `classic` | 经典白字黑边 | 白字 + 粗黑描边 |
| `caption_bar` | 半透明黑底字幕条 | 白字 + 圆角半透明黑底条 |
| `center_bold` | 居中大号纯色 | 明黄粗体、无描边、居中放大 |
| `neon` | 霓虹发光 | 白字 + 青色描边 + 阴影发光（两层） |
| `top_bottom` | 经典上下字幕 | 白字黑边，供双槽模板上下句使用 |

### 模板 JSON 结构（示例）

```json
{
  "id": "cqbq_7e01c7ce8e1cc5f902bd",
  "name": "Panda金馆长熊猫·01",
  "baseImage": "templates/img/cqbq_7e01c7ce8e1cc5f902bd.webp",
  "slots": [
    {
      "id": "caption", "type": "text",
      "rect": [0.04, 0.8175, 0.96, 0.9762],
      "maxChars": 34, "defaultStyle": "caption_bar", "maxLines": 2, "zIndex": 1
    }
  ],
  "tags": ["Panda金馆长熊猫", "熊猫头", "斗图", "无语", "嘲讽", "搞笑"],
  "source": "chinesebqb",
  "sourceUrl": "https://zhaoolee.com/ChineseBQB/media/....jpg",
  "license": "ChineseBQB open data ...",
  "canvas": { "extendTop": 0, "extendBottom": 0.26, "fill": "#FFFFFF" }
}
```

字段说明：

- **Template**：`id`、`baseImage`（assets 相对路径）、`slots[]`、`source`、`tags[]`、`license`；可选 `name`、`sourceUrl`、`canvas`、`allowedStyles[]` / `styles[]`。
- **Slot**：`id`、`type: "text" | "image" | "sticker"`、`rect`（归一化 `[l,t,r,b]`，相对最终画布，含加长区）、`maxChars?`、`defaultStyle?`、`maxLines?`、`fontMax?`、`fontMin?`、`rotation?`、`zIndex?`。
- **Layer**：`type`、`content`、`zIndex`、`transform {x,y,scale,rotation,opacity}`（`MemeLayer` 另带 `slotId/rect/styleId` 供渲染使用）。
- **allowedStyles**：模板可指定允许的风格子集；未指定（或 `styles` 为空）默认全部 5 个 preset 可用。`defaultStyle` 不在允许列表时回退到允许列表第一个；请求了未允许的风格同样回退。
- **canvas**：`extendBottom` / `extendTop` 为相对底图高度的加长比例；`fill` 是画布底色（先铺底再贴底图，用于底部加长字幕区）。

### 版式规则（指令 A 导入时自动分析）

1. 检测图片顶部/底部连续近纯色（亮或暗、行内波动 ≤ 20）的空白带，占比在 14%–36% 之间才采用；
2. 上、下都有空白 → 双槽（`top` / `bottom`，`top_bottom` 风格，`maxChars=18`）；
3. 只有一侧空白 → 单槽（`classic`，`maxChars=28`）；
4. 没有可用空白 → 下方加长 26% 白底字幕区（`caption_bar`，`maxChars=34`）；
5. 文字区域都留 4% 左右边距，不覆盖原图主体/面部区域。当前 857 套中 788 套为「下方加长字幕区」（`caption_bar`）、60 套单槽空白（`classic`）、9 套双槽（`top_bottom`）。

## 2. 接口签名

### 纯 Kotlin 核心（`data/MemeCore.kt`，无 Android 依赖，可 JVM 单测）

```kotlin
object MemeParser {
    fun parseTemplate(json: String): MemeTemplate?   // 缺 id / baseImage / 坏 JSON → null，不抛异常
    fun parseStyle(json: String): MemeStyle?
    fun parseHotPack(json: String): HotPack
}

object MemeComposer {
    fun allowedStyleIds(template: MemeTemplate, styles: List<MemeStyle>): List<String>
    fun resolveStyleId(template: MemeTemplate, styleId: String?, styles: List<MemeStyle>): String?
    fun buildLayers(template: MemeTemplate, inputs: Map<String, String>, styleId: String?, styles: List<MemeStyle>): List<MemeLayer>
    fun distributeText(template: MemeTemplate, rawText: String): Map<String, String>
}

object MemeText {
    fun normalize(raw: String): String
    fun truncate(raw: String, maxChars: Int): String
    fun wrap(text: String, maxWidth: Float, measure: (String) -> Float): List<String>
    fun fit(text: String, maxWidth: Float, maxHeight: Float, maxFont: Float, minFont: Float,
            maxLines: Int, lineSpacing: Float, measureAt: (String, Float) -> Float): MemeTextFit
}

object MemeSearch {
    fun search(templates: List<MemeTemplate>, hotPack: HotPack?, query: String,
               tags: List<String> = emptyList(), source: String = "all"): List<MemeTemplate>
}
```

### Android 渲染与资源（`data/MemeEngine.kt`）

```kotlin
data class MemeResult(val bitmap: Bitmap, val png: ByteArray)

object MemeEngine {
    fun styles(ctx: Context): List<MemeStyle>
    fun templates(ctx: Context): List<MemeTemplate>
    fun hotPack(ctx: Context): HotPack
    fun template(ctx: Context, id: String): MemeTemplate?
    /** 贴纸库：按 category 列出 assets/stickers 下的文件名（all / hot / tpl / 热门库分类名） */
    fun getStickers(ctx: Context, category: String = "all"): List<String>
    /** 搜索：source = "hot" 只查 hot_pack.json；"all" 查全量模板元数据（热榜 label/tags 加权）；未知 source 返回空列表 */
    fun searchMemes(ctx: Context, query: String, tags: List<String> = emptyList(), source: String = "all"): List<MemeTemplate>
    /** 合成入口：按 slots 填充 inputs 生成 Layer → zIndex 排序叠加绘制 → PNG，宽度上限 512px */
    fun render(ctx: Context, template: MemeTemplate, inputs: Map<String, String>, styleId: String? = null): MemeResult?
    /** 一句话自动分配槽位（单槽整句 / 两槽按第一个标点拆上下句） */
    fun renderText(ctx: Context, template: MemeTemplate, text: String, styleId: String? = null): MemeResult?
}
```

### 界面接入（`ui/StickerPanel.kt`）

V3.8 起合成面板有三层可选范围（**857 套图库模板全部可选**，不再只靠关键词命中才出现）：

- **分类条**：`推荐` / `热门` / 按模板数降序的各分类 chip（如「白色小人 90」「Panda金馆长熊猫 90」「猫和老鼠 70」…共 42 类；分类名 = 模板 `tags[0]`）。
  - 有文案时「推荐」= 27 套精选（`StickerMaker`）+ **全部**命中的图库模板（`MemeEngine.searchMemes(text, source="all")`，热门包加权排前，不再截断 12 套）；
  - 无文案时「推荐」= 热门模板（`hot_pack.json` 56 条）+ 其余图库模板（按分类热度排），可直接选图库模板发底图；
  - `热门` = 仅 `hot_pack.json` 的 56 条；任一分类 = 该分类全部模板（有文案就实时配字合成）。
- **风格条**：`自动`（用模板自带默认样式）/`经典白字` classic/`字幕条` caption_bar/`居中大字` center_bold/`霓虹` neon/`上下字幕` top_bottom —— 只作用于图库模板，同一张模板可切换 5 种样式。
- 图库模板用 `MemeEngine.renderText(ctx, tpl, text, styleOpt)` 出图（PNG，≤512 宽），点选后走原 `sendStickerImage` 通道发送；长按可「保存到相册」（PNG）。
- 网格每页 30 张、下滑自动加载；底栏显示总套数（如无文案推荐「共 857 套模板」、热门「共 56 套模板」、猫和老鼠「共 70 套模板」）。

## 3. 脚本

### 指令 A：`scripts/import_templates.py`

数据源按顺序尝试，失败跳过并写入 `scripts/import_report.json`：

1. **ChineseBQB**（可用）：读 `catalog/index.json` 分类列表 → 按 `--category` 下载该分类（`catalog/<slug>.json`，失败回退 `catalog/search.json`）→ 只取静态图 → 分析空白/加长画布 → 生成模板 + webp 缩略图（回退原图）。
2. **meme.github.io**（当前不可用）：尝试模板目录，404/超时记入失败清单。
3. **Imgflip**（当前不可用）：`api.imgflip.com/get_memes` 超时记入失败清单。

要求落实：幂等（已存在 `<id>.template.json` 直接跳过、不改写旧模板；同分类重复运行选出同一批）；必须 `license` 非空才写入；没有全量导入；输出导入数量与失败清单。

本次执行命令：

```bash
python scripts/import_templates.py --source all \
  --category "Panda金馆长熊猫🐼:36" --category "白色小人👶🏻:32" --category "猫和老鼠:28" \
  --category "是喵星人啦🐱:24" --category "沙雕企鹅🐧:22" --category "滑稽大佬😏:22" \
  --category "小幺鸡🐔:20" --category "可爱的女孩纸👧:20" --category "程序员:20" \
  --category "打电话:18" --category "表情符号:18"
```

批次一（V3.7）：结果 **新增 217 套 + 先前试跑 2 套 = 219 套**（11 个高频语义分类）；失败清单 2 条：`meme.github.io` 模板目录 404、`imgflip` API 超时（均如实记录，无伪造导入）。

批次二（V3.8 批量扩充）：`--source chinesebqb --no-other-sources` 传入 45 个分类（原 11 类加量 + 34 个新分类：狗/猪/仓鼠/熊本熊/开心鸭/假笑男孩/苏大强/罗翔/马保国/奥特曼/柯南/海绵宝宝/杰尼龟/皮卡丘/姚明/张学友/鲁迅/胖虎/鹦鹉/乌龟/鸽子/斗图之王/全是心心/火柴人/猫咪日常/哆啦A梦/小猪佩奇/黑神话悟空/蔡徐坤/甄嬛传/同福客栈/旅行青蛙/饮茶哥/黑人抬棺），每类目标量 `分类名:数量`。结果 **新增 638 套，累计 857 套 / 42 个有效分类**；失败清单 1 条：单张 webp 下载读超时（`cqbq_cbe8fd24d6e942ea81d6`，已跳过）。新分类均在 `CATEGORY_TAGS` 里配了语义标签（`tags_for` 精确优先，`tags[0]` 为分类名）；图片下载超时改为 8s 不重试，避免个别慢图拖住整批（首次 25s×2 的批次卡在姚明分类被中止后重跑）。

### 指令 B：`scripts/propose_hot.py`

只读候选提案，不写模板库，且拒绝输出到 `hot_pack.json`：

```bash
python scripts/propose_hot.py --index <ChineseBQB search.json> \
  --category "Panda金馆长熊猫" --category "猫和老鼠" --category "是喵星人" --category "白色小人" \
  --count 24
```

产出 `scripts/candidate_hot.json`（20 条，每条 `id/title/tags/sourceUrl/why`）。`--mode recent` 用索引尾部近似「最近更新/新增」（索引无时间字段，已在 why 中注明需人工核对）。

**人工合并到 hot_pack.json（当前 56 条 = V3.7 的 32 条 + V3.8 从新分类人工挑选的 24 条，非自动写入）：**
1. 打开 `scripts/candidate_hot.json` 筛选候选；
2. 确认对应模板已在 `assets/templates/` 中（`cqbq_<id>`）；
3. 在 `assets/stickers/hot_pack.json` 的 `items` 里追加 `{templateId, label, tags}`，更新 `updatedAt`；
4. 重跑单测（会校验 hot_pack 引用的模板都存在）。

## 4. 测试

```bash
# 单元测试（16 个用例，纯 JVM，不需要模拟器/联网）
./gradlew testDebugUnitTest

# 构建
./gradlew assembleDebug
```

覆盖用例：

- `parseTemplate_missingFieldsTolerated`：模板缺字段（缺 slots/rect/styles 用默认值；缺 id 或 baseImage、坏 JSON 返回 null）
- `parseStyle_readsPresetFields`：风格字段解析（glow / background / fontScale）
- `assets_haveFiveStylePresets`：真实资源正好 5 个 preset 且 id 为 5 种预期
- `assets_importedTemplates_validAndCount`：模板数在 **800–1700**（当前 857）、每个都有 license/槽位/底图、文件名与 id 一致
- `assets_hotPack_entriesResolveToTemplates`：hot_pack 至少 **40** 条（当前 56），条目都指向存在的模板
- `buildLayers_normalCompose_sortedByZIndex`：正常合成，Layer 按 zIndex 排序、坐标/风格正确
- `buildLayers_emptySlots_skipped`：空槽位跳过、不报错
- `buildLayers_truncatesByMaxChars`：超 `maxChars` 截断并补「…」
- `styleResolution_respectsAllowedStylesAndDefault`：allowedStyles / defaultStyle / 请求风格回退
- `textTruncate_handlesMaxChars`、`textWrap_breaksByWidth`、`textFit_normalAndOverflow`：超长文字截断、折行、末行省略号
- `distributeText_singleAndTwoSlots`：槽位文案分配
- `search_hotHitsOnlyHotPackTemplates`：hot 命中（含句子内嵌关键词、标签过滤）
- `search_allSourceAndEmptyResult`：all 搜索、空结果
- `search_unknownSourceReturnsEmpty`：未知 source 返回空列表

## 5. 手动验收步骤（模拟器）

1. 安装新包：`adb install -r app/build/outputs/apk/debug/app-debug.apk`；
2. 打开聊天「打个招呼」，点表情按钮打开面板 → 切到「合成表情」（无文案）：
   - 分类条：`推荐 / 热门 / 白色小人 90 / Panda金馆长熊猫 90 / 猫和老鼠 70 / …`；风格条：`自动 / 经典白字 / 字幕条 / 居中大字 / 霓虹 / 上下字幕`；
   - 底栏「共 857 套模板」，网格显示热门模板 + 图库模板（可直接下滑浏览）；
3. 点「猫和老鼠 70」→ 底栏「共 70 套模板」，网格为猫和老鼠模板；点「热门」→「共 56 套模板」；
4. 点聊天输入框输入一句中文（如「今天不想上班」，模拟器已装搜狗输入法可拼音输入；自动化可用 ADBKeyboard 注入）；
5. 切「推荐」→ 27 套精选在最前 + 全部命中的图库模板（底栏总数为 27 + 命中数，不再截断 12 套）；
6. 留在某分类（如「猫和老鼠 70」）→ 模板实时叠加文案字幕（默认黑底字幕条）；点风格「霓虹」→ 字幕变为青色发光字；点「自动」恢复；
7. 点选一张 → 底栏「已选：猫和老鼠·…」→ 点「发送表情」：聊天里出现合成图（PNG 发送成功）；
8. 长按图库模板 →「保存到相册」走 PNG 保存；长按精选模板仍可收藏/保存。

已在 Pixel_8_API_36 模拟器完成上述 1、2、3、5、6、7 步验证（无崩溃日志）。

## 6. 变更文件

- 新增：`app/src/main/java/com/cheffoodie/app/data/MemeCore.kt`、`MemeEngine.kt`
- 新增资源：`assets/styles/*.json`（5）、`assets/templates/*.template.json` + `img/*.webp`（219 套）、`assets/stickers/hot_pack.json`
- 修改：`ui/StickerPanel.kt`（合成面板接图库模板）、`app/build.gradle.kts`（`testImplementation junit:4.12`，版本 3.7）
- 新增脚本：`scripts/import_templates.py`、`scripts/propose_hot.py`、产出 `scripts/candidate_hot.json`、`scripts/import_report.json`
- 新增测试：`app/src/test/java/com/cheffoodie/app/data/MemeCoreTest.kt`
- 新增文档：`docs/meme-engine.md`


## 7. V3.8 变更（批量扩充 + 全量可选 + 热门包 56）

- 模板库：219 套 / 11 分类 → **857 套 / 42 分类**（`import_templates.py` 增加 34 个新分类标签、`tags_for` 精确优先、单图下载超时 8s 不重试、每分类完成打印日志）；`assets/templates` 约 12 MB（APK 从 32.9 MB 增至约 42 MB）。
- 热门包：`hot_pack.json` 32 → **56 条**（新增狗、罗翔、奥特曼、柯南、甄嬛传、同福客栈、黑人抬棺、心心、杰尼龟、马保国、黑神话悟空、姚明、猪、斗图之王等分类条目）。
- 合成面板（`ui/StickerPanel.kt`）：分类条（推荐/热门/42 分类）+ 风格条（自动 + 5 种 preset）；图库模板全部可选、无需关键词命中；有文案时「推荐」= 精选 27 + 全量命中；无文案时可按分类浏览并直接发底图；分页 30 张。
- 版本 `3.8 / versionCode 37`；单测 16 个通过（模板数断言 800–1700、hot_pack ≥ 40）；模拟器实测无崩溃。
