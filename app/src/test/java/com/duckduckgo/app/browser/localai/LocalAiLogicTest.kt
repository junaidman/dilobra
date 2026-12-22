// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.localai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

class LocalAiLogicTest {

    @Test
    fun systemPromptAlwaysIncludesCurrentDateAndTime() {
        val now = ZonedDateTime.of(2026, 12, 22, 11, 20, 0, 0, ZoneOffset.UTC)
        val prompt = LocalAiEngine.buildSystemPrompt(
            now = now,
            pageContext = AiPageContext("Example Page", "https://example.com", "Article body text"),
            webSources = listOf(AiSource("News Item", "https://news.example/1", "news.example", "Fresh update")),
        )
        assertTrue(prompt.contains("2026"))
        assertTrue(prompt.contains("December"))
        assertTrue(prompt.contains("Example Page"))
        assertTrue(prompt.contains("Fresh update"))
    }

    @Test
    fun datedQueryAddsMonthAndYearForFreshQueries() {
        val today = LocalDate.of(2026, 12, 22)
        val q = LocalAiWebSearch.buildDatedQuery("latest tech news", today)
        assertTrue(q.contains("December 2026"))
        assertEquals("latest news 2025", LocalAiWebSearch.buildDatedQuery("latest news 2025", today))
        assertTrue(LocalAiWebSearch.shouldUseWebSearch("What is the latest score today?", false))
        assertFalse(LocalAiWebSearch.shouldUseWebSearch("Explain recursion simply", false))
    }

    @Test
    fun ssrfDefenseBlocksPrivateLocalAndNonWebUrls() {
        assertTrue(LocalAiWebSearch.isSafePublicUrl("https://example.com/article"))
        assertFalse(LocalAiWebSearch.isSafePublicUrl("http://localhost:8080/admin"))
        assertFalse(LocalAiWebSearch.isSafePublicUrl("http://127.0.0.1/secret"))
        assertFalse(LocalAiWebSearch.isSafePublicUrl("http://10.0.0.1/internal"))
        assertFalse(LocalAiWebSearch.isSafePublicUrl("http://192.168.1.1/router"))
        assertFalse(LocalAiWebSearch.isSafePublicUrl("http://169.254.169.254/latest/meta-data"))
        assertFalse(LocalAiWebSearch.isSafePublicUrl("file:///etc/passwd"))
        assertFalse(LocalAiWebSearch.isSafePublicUrl("javascript:alert(1)"))
    }

    @Test
    fun markdownParserHandlesTablesBulletsHeadingsAndCodeBlocks() {
        val md = """
            ## Summary
            - First **bold** point
            - Second `code` point

            | Name | Score |
            | --- | --- |
            | Alpha | 95 |
            | Beta | 88 |

            ```kotlin
            val x = 1
            ```
        """.trimIndent()
        val blocks = LocalAiMarkdown.parseBlocks(md)
        assertTrue(blocks[0] is MdBlock.Heading)
        assertTrue(blocks[1] is MdBlock.BulletList)
        assertTrue(blocks[2] is MdBlock.Table)
        val table = blocks[2] as MdBlock.Table
        assertEquals(listOf("Name", "Score"), table.headers)
        assertEquals(2, table.rows.size)
        assertTrue(blocks[3] is MdBlock.CodeBlock)
        val plain = LocalAiMarkdown.toPlainText(md)
        assertFalse(plain.contains("**"))
        assertFalse(plain.contains("```"))
    }

    @Test
    fun htmlStripperRemovesScriptsStylesAndEntities() {
        val html = "<html><head><style>body{color:red}</style><script>alert(1)</script></head><body>Hello &amp; <b>world</b>!</body></html>"
        assertEquals("Hello & world !", LocalAiWebSearch.stripHtmlToText(html))
    }

    @Test
    fun modelHostAllowListRestrictsDownloadsToHuggingFace() {
        assertTrue(LocalAiModelManager.isAllowedModelHost("huggingface.co"))
        assertTrue(LocalAiModelManager.isAllowedModelHost("cdn-lfs-us-1.huggingface.co"))
        assertTrue(LocalAiModelManager.isAllowedModelHost("cas-bridge.xethub.hf.co"))
        assertFalse(LocalAiModelManager.isAllowedModelHost("evil.example"))
        assertFalse(LocalAiModelManager.isAllowedModelHost("not-huggingface.co"))
    }
}
