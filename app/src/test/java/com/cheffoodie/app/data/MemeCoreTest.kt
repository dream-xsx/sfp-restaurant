package com.cheffoodie.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class MemeCoreTest {

    private fun assetsDir(name: String): File {
        val candidates = listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name"))
        return candidates.firstOrNull { it.isDirectory } ?: error("找不到资源目录 $name，cwd=${File(".").absolutePath}")
    }

    // ---------------- 模板缺字段 / 解析容错 ----------------

    @Test
    fun parseTemplate_missingFieldsTolerated() {
        val minimal = MemeParser.parseTemplate("""{"id":"t1","baseImage":"templates/img/a.webp"}""")
        assertNotNull(minimal)
        assertEquals(emptyList<MemeSlot>(), minimal!!.slots)
        assertNull(minimal.allowedStyles)
        assertEquals("local", minimal.source)
        assertTrue(minimal.tags.isEmpty())

        val partial = MemeParser.parseTemplate(
            """{"id":"t2","baseImage":"a.webp","slots":[{"id":"cap"}],"styles":["classic"]}"""
        )!!
        assertEquals(1, partial.slots.size)
        assertEquals("text", partial.slots[0].type)
        assertEquals(0.05f, partial.slots[0].rect.left, 0.0001f) // 缺 rect 给保守默认区
        assertEquals(0.96f, partial.slots[0].rect.bottom, 0.0001f)
        assertEquals(listOf("classic"), partial.allowedStyles)

        // 缺必填字段 / 非法 JSON / 尾部脏数据：返回 null 而不是抛异常
        assertNull(MemeParser.parseTemplate("""{"id":"only-id"}"""))
        assertNull(MemeParser.parseTemplate("""{"baseImage":"x.png"}"""))
        assertNull(MemeParser.parseTemplate("""not json"""))
        assertNull(MemeParser.parseTemplate("""{"id":"x","baseImage":"y"} trailing"""))
        assertNull(MemeParser.parseStyle("""{"name":"没有 id"}"""))
    }

    @Test
    fun parseStyle_readsPresetFields() {
        val s = MemeParser.parseStyle(
            """{"id":"neon","name":"霓虹","fill":"#FFFFFF","stroke":"#00E5FF","strokeWidth":0.08,
               "glow":{"color":"#00E5FF","radius":0.45,"layers":2},"fontScale":1.1}"""
        )!!
        assertEquals("neon", s.id)
        assertEquals("霓虹", s.name)
        assertEquals("#FFFFFF", s.fill)
        assertNotNull(s.glow)
        assertEquals(2, s.glow!!.layers)
        assertEquals(1.1f, s.fontScale, 0.0001f)
        assertNull(s.background)
    }

    // ---------------- 真实资源验收 ----------------

    @Test
    fun assets_haveFiveStylePresets() {
        val files = assetsDir("styles").listFiles { f -> f.name.endsWith(".json") }?.sortedBy { it.name }.orEmpty()
        assertEquals("应有 5 个风格预设文件", 5, files.size)
        val styles = files.map { f ->
            MemeParser.parseStyle(f.readText(Charsets.UTF_8)) ?: error("风格预设解析失败 ${f.name}")
        }
        assertEquals(
            listOf("caption_bar", "center_bold", "classic", "neon", "top_bottom"),
            styles.map { it.id }.sorted()
        )
        assertNotNull("caption_bar 应有半透明底条", styles.first { it.id == "caption_bar" }.background)
        assertNotNull("neon 应有发光", styles.first { it.id == "neon" }.glow)
    }

    @Test
    fun assets_importedTemplates_validAndCount() {
        val dir = assetsDir("templates")
        val files = dir.listFiles { f -> f.name.endsWith(".template.json") }?.sortedBy { it.name }.orEmpty()
        assertTrue("模板数量应在 800–1700 之间，实际 ${files.size}", files.size in 800..1700)
        for (f in files) {
            val t = MemeParser.parseTemplate(f.readText(Charsets.UTF_8)) ?: fail("模板解析失败 ${f.name}").let { return }
            assertTrue("${f.name} 缺 license", t.license.isNotBlank())
            assertEquals("${f.name} 文件名与 id 不一致", "${t.id}.template.json", f.name)
            assertTrue("${f.name} 没有槽位", t.slots.isNotEmpty())
            assertTrue("${f.name} 底图不存在 ${t.baseImage}", File(dir, t.baseImage.removePrefix("templates/")).isFile)
        }
    }

    @Test
    fun assets_hotPack_entriesResolveToTemplates() {
        val dir = assetsDir("stickers")
        val pack = MemeParser.parseHotPack(File(dir, "hot_pack.json").readText(Charsets.UTF_8))
        assertTrue(pack.updatedAt.isNotBlank())
        assertTrue("hot_pack 至少 40 条，实际 ${pack.items.size}", pack.items.size >= 40)
        val ids = assetsDir("templates").listFiles { f -> f.name.endsWith(".template.json") }
            .orEmpty().map { it.name.removeSuffix(".template.json") }.toSet()
        for (it in pack.items) {
            assertTrue("hot_pack 引用了不存在的模板 ${it.templateId}", it.templateId in ids)
            assertTrue(it.label.isNotBlank())
        }
    }

    // ---------------- 正常合成 / 空槽位 / 图层顺序 ----------------

    private val twoSlotTpl = MemeParser.parseTemplate(
        """{"id":"t","baseImage":"a.png","slots":[
             {"id":"bottom","type":"text","rect":[0.05,0.8,0.95,0.96],"maxChars":10,"zIndex":2},
             {"id":"top","type":"text","rect":[0.05,0.03,0.95,0.2],"defaultStyle":"top_bottom","zIndex":1}
           ]}"""
    )!!

    private val fiveStyles = listOf(
        MemeStyle("classic"), MemeStyle("caption_bar"), MemeStyle("center_bold"),
        MemeStyle("neon"), MemeStyle("top_bottom")
    )

    @Test
    fun buildLayers_normalCompose_sortedByZIndex() {
        val layers = MemeComposer.buildLayers(
            twoSlotTpl,
            mapOf("top" to "第一句", "bottom" to "第二句"),
            styleId = null,
            styles = fiveStyles
        )
        assertEquals(listOf("top", "bottom"), layers.map { it.slotId })
        assertEquals(listOf("第一句", "第二句"), layers.map { it.content })
        assertEquals(listOf(1, 2), layers.map { it.zIndex })
        assertEquals("text", layers[0].type)
        assertEquals(0.5f, layers[0].transform.x, 0.0001f)
        assertEquals(0.5f, layers[1].transform.x, 0.0001f)
        // 未指定风格 → 取槽位 defaultStyle（top_bottom），并全局统一
        assertEquals("top_bottom", layers[0].styleId)
        assertEquals("top_bottom", layers[1].styleId)
    }

    @Test
    fun buildLayers_emptySlots_skipped() {
        assertTrue(MemeComposer.buildLayers(twoSlotTpl, emptyMap(), null, fiveStyles).isEmpty())
        assertTrue(
            MemeComposer.buildLayers(
                twoSlotTpl,
                mapOf("top" to "   ", "bottom" to "\n\t", "other" to "不存在槽位"),
                null, fiveStyles
            ).isEmpty()
        )
        // 只有一半槽位有内容：只出有内容的图层，不报错
        val one = MemeComposer.buildLayers(twoSlotTpl, mapOf("bottom" to "只填下面"), null, fiveStyles)
        assertEquals(1, one.size)
        assertEquals("bottom", one[0].slotId)
    }

    @Test
    fun buildLayers_truncatesByMaxChars() {
        val layers = MemeComposer.buildLayers(
            twoSlotTpl,
            mapOf("bottom" to "一二三四五六七八九十十一十二"),
            null, fiveStyles
        )
        val content = layers.first { it.slotId == "bottom" }.content
        assertEquals(10, content.length)
        assertTrue(content.endsWith("…"))
    }

    // ---------------- 风格取舍 ----------------

    @Test
    fun styleResolution_respectsAllowedStylesAndDefault() {
        val limited = MemeParser.parseTemplate(
            """{"id":"a","baseImage":"a.png","allowedStyles":["neon","classic"],
               "slots":[{"id":"s","rect":[0.1,0.1,0.9,0.3],"defaultStyle":"center_bold"}]}"""
        )!!
        // defaultStyle 不在 allowedStyles 里 → 退回允许列表第一个
        assertEquals("neon", MemeComposer.resolveStyleId(limited, null, fiveStyles))
        assertEquals("classic", MemeComposer.resolveStyleId(limited, "classic", fiveStyles))
        // 请求未允许的风格 → 回退
        assertEquals("neon", MemeComposer.resolveStyleId(limited, "caption_bar", fiveStyles))
        assertEquals(listOf("neon", "classic"), MemeComposer.allowedStyleIds(limited, fiveStyles))

        // 不指定 allowedStyles → 默认全部可用
        val free = MemeParser.parseTemplate(
            """{"id":"b","baseImage":"b.png","slots":[{"id":"s","rect":[0.1,0.1,0.9,0.3],"defaultStyle":"center_bold"}]}"""
        )!!
        assertEquals("center_bold", MemeComposer.resolveStyleId(free, null, fiveStyles))
        assertEquals("neon", MemeComposer.resolveStyleId(free, "neon", fiveStyles))
        assertEquals(5, MemeComposer.allowedStyleIds(free, fiveStyles).size)
    }

    // ---------------- 超长文字截断 / 折行 ----------------

    @Test
    fun textTruncate_handlesMaxChars() {
        assertEquals("一二三…", MemeText.truncate("一二三四五六", 4))
        assertEquals("一二三四五六", MemeText.truncate("一二三四五六", 0))
        assertEquals("一二三四五六", MemeText.truncate("一二三四五六", 6))
        assertEquals("…", MemeText.truncate("一二三", 1))
        assertEquals("a b c", MemeText.normalize("  a\n b\t  c  "))
    }

    @Test
    fun textWrap_breaksByWidth() {
        val measure: (String, Float) -> Float = { s, size -> s.length * size }
        // 每字 10px，宽 30px → 3 字一行
        val lines = MemeText.wrap("abcdef", 30f) { measure(it, 10f) }
        assertEquals(listOf("abc", "def"), lines)
        assertTrue(MemeText.wrap("   ", 30f) { measure(it, 10f) }.isEmpty())
    }

    @Test
    fun textFit_normalAndOverflow() {
        val measure: (String, Float) -> Float = { s, size -> s.length * size }

        // 正常：短文案直接取最大字号，一行放下
        val normal = MemeText.fit("你好", 200f, 100f, 50f, 20f, 2, 1.2f, measure)
        assertEquals(50f, normal.size, 0.001f)
        assertEquals(listOf("你好"), normal.lines)

        // 超长：到最小字号仍放不下 → 缩到 minFont、限制行数、末行省略号
        val long = "这是一段特别特别长的文字用来测试超长文本的换行截断逻辑是否可靠"
        val over = MemeText.fit(long, 200f, 120f, 50f, 20f, 2, 1.2f, measure)
        assertEquals(20f, over.size, 0.001f)
        assertTrue(over.lines.size <= 2)
        assertTrue("末行应以省略号结尾: ${over.lines}", over.lines.last().endsWith("…"))
        // 每行（含省略号）宽度不应明显超出区域
        over.lines.forEach { assertTrue(measure(it, over.size) <= 200f) }

        // 空间足够但行数够：中等字号折行成功，不一定缩到最小
        val medium = MemeText.fit("abcdefghijklmnopqrstuvwxyz", 200f, 100f, 50f, 10f, 3, 1.2f, measure)
        assertTrue(medium.lines.size <= 3)
        assertTrue(medium.size in 10f..50f)
        assertEquals("abcdefghijklmnopqrstuvwxyz", medium.lines.joinToString(""))
    }

    // ---------------- 槽位拆句 ----------------

    @Test
    fun distributeText_singleAndTwoSlots() {
        val one = MemeParser.parseTemplate("""{"id":"1","baseImage":"a","slots":[{"id":"cap","rect":[0.1,0.8,0.9,0.96]}]}""")!!
        assertEquals(mapOf("cap" to "今天也要开心"), MemeComposer.distributeText(one, "今天也要开心"))
        assertTrue(MemeComposer.distributeText(one, "   ").isEmpty())

        assertEquals(mapOf("top" to "你好", "bottom" to "世界"), MemeComposer.distributeText(twoSlotTpl, "你好，世界"))
        // 没标点：整句放最后一个槽
        assertEquals(mapOf("bottom" to "你好世界"), MemeComposer.distributeText(twoSlotTpl, "你好世界"))
    }

    // ---------------- 搜索：hot 命中 / 空结果 / 未知 source ----------------

    private val t1 = MemeParser.parseTemplate("""{"id":"t1","baseImage":"a","name":"白色小人","tags":["沙雕","无语"]}""")!!
    private val t2 = MemeParser.parseTemplate("""{"id":"t2","baseImage":"b","name":"猫猫","tags":["猫","可爱"]}""")!!
    private val t3 = MemeParser.parseTemplate("""{"id":"t3","baseImage":"c","name":"熊猫头","tags":["熊猫头","斗图"]}""")!!
    private val all3 = listOf(t1, t2, t3)
    private val hot = MemeParser.parseHotPack(
        """{"updatedAt":"2026-12-24","items":[
             {"templateId":"t1","label":"白色小人-无语","tags":["无语","沙雕"]},
             {"templateId":"t3","label":"熊猫头-无语","tags":["无语","熊猫"]},
             {"templateId":"不存在","label":"幽灵","tags":["无语"]}
           ]}"""
    )

    @Test
    fun search_hotHitsOnlyHotPackTemplates() {
        val hits = MemeSearch.search(all3, hot, "无语", emptyList(), "hot")
        assertEquals(listOf("t1", "t3"), hits.map { it.id })
        // 句子内嵌关键词也能命中
        assertEquals(listOf("t1", "t3"), MemeSearch.search(all3, hot, "今天真的好无语啊", emptyList(), "hot").map { it.id })
        // 空 query：按热榜顺序返回 hot 模板（忽略失效引用）
        assertEquals(listOf("t1", "t3"), MemeSearch.search(all3, hot, "", emptyList(), "hot").map { it.id })
        // 按标签过滤
        assertEquals(listOf("t3"), MemeSearch.search(all3, hot, "", listOf("熊猫"), "hot").map { it.id })
    }

    @Test
    fun search_allSourceAndEmptyResult() {
        val hits = MemeSearch.search(all3, hot, "无语", emptyList(), "all")
        assertTrue(hits.map { it.id }.containsAll(listOf("t1", "t3")))
        assertFalse("未命中的模板不应返回", hits.any { it.id == "t2" })
        // 热门条目标签也参与 all 搜索并加权：t1/t3 排在前面
        assertEquals(listOf("t2"), MemeSearch.search(all3, hot, "", listOf("猫"), "all").map { it.id })
        // 空结果
        assertTrue(MemeSearch.search(all3, hot, "完全不存在词", emptyList(), "all").isEmpty())
        assertTrue(MemeSearch.search(all3, hot, "完全不存在词", emptyList(), "hot").isEmpty())
        assertTrue(MemeSearch.search(all3, hot, "无语", listOf("不存在的标签"), "all").isEmpty())
    }

    @Test
    fun search_unknownSourceReturnsEmpty() {
        assertTrue(MemeSearch.search(all3, hot, "无语", emptyList(), "trending").isEmpty())
        assertTrue(MemeSearch.search(all3, hot, "", emptyList(), "").isEmpty())
        assertTrue(MemeSearch.search(all3, null, "无语", emptyList(), "hot").isEmpty())
    }
}
