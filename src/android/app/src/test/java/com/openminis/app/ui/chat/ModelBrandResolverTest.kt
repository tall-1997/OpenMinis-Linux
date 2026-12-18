package com.openminis.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [T-usage-topbar-brand-icon] Keyword-scoring matrix for the top-bar vendor
 * logo. The resolver asserts a brand from a model name — a misattributed
 * logo reads as a routing fact, so every edge below is a contract.
 */
class ModelBrandResolverTest {

    /** Unrecognized non-empty references fall back to the OpenAI mark. */
    private val FALLBACK = ModelBrandResolver.FALLBACK_BRAND

    private fun resolve(modelId: String? = null, displayName: String? = null) =
        ModelBrandResolver.resolve(modelId, displayName)

    // ── Type independence (the relay bug) ─────────────────────────────

    /**
     * [T-brand-model-name-first] Regression for "picker shows only fallbacks":
     * the resolver used to take the provider type and short-circuit
     * `openAI -> openai` BEFORE scoring the model name, so a relay configured
     * as OpenAI painted its whole 22-model catalog with one logo. The type is
     * no longer an input at all — resolution depends on the model reference
     * alone, which is also why every call site now behaves identically.
     */
    @Test
    fun relayCatalogResolvesEachVendorIndependently() {
        // The exact ids from the reported relay catalog.
        assertEquals("zhipu", resolve("glm-5.3"))
        assertEquals("zhipu", resolve("GLM-5.3-Flash", "GLM-5.3-Flash"))
        assertEquals("kimi", resolve("Kimi-K2.6"))
        assertEquals("kimi", resolve("Kimi-K3"))
        assertEquals("minimax", resolve("minimax-m3"))
        assertEquals("deepseek", resolve("deepseek-v4.1-flash"))
        assertEquals("gemini", resolve("gemini-4-argon"))
        assertEquals("grok", resolve("grok-4.7"))
        assertEquals("openai", resolve("gpt-6-luna"))
    }

    /**
     * [T-brand-resolve-exact] Group-chat avatars need the scan WITHOUT the
     * OpenAI fallback: an unrecognized speaker must return null (→ initial
     * letter), while resolve() keeps filling the icon slot with the fallback
     * mark. Two entry points, two documented semantics, one keyword table.
     */
    @Test
    fun resolveExactReturnsNullForUnrecognizedButResolveFallsBack() {
        assertNull(ModelBrandResolver.resolveExact("custom-alias-7", null))
        assertEquals("openai", ModelBrandResolver.resolve("custom-alias-7", null))
        assertEquals("zhipu", ModelBrandResolver.resolveExact("glm-5.3"))
        assertNull(ModelBrandResolver.resolveExact(null, null))
        // Chinese aliases merged from the retired GroupChat table.
        assertEquals("zhipu", ModelBrandResolver.resolveExact(null, "智谱清言"))
        assertEquals("kimi", ModelBrandResolver.resolveExact(null, "月之暗面"))
    }

    /**
     * [T-brand-avatar-single-source] VendorMark must render the SAME
     * ModelBrandIcon the picker uses — the retired hand-drawn geometric glyphs
     * were a second truth source that drifted from the real logos. Guard
     * against reintroducing a private drawing path.
     */
    @Test
    fun vendorMarkRendersBrandIconsNotHandDrawnGlyphs() {
        val source = com.openminis.app.ProductionSources.read("ui/chat/VendorMark.kt")
        assertTrue(
            "VendorMark must delegate to ModelBrandIcon",
            source.contains("ModelBrandIcon("),
        )
        assertTrue(
            "VendorMark must NOT reintroduce hand-drawn vendor glyphs",
            !source.contains("vendorPaint") && !source.contains("VendorPaint"),
        )
    }

    // (1.16 retired GroupChat.vendorKey and moved the vendor aliases into
    // BrandKeywordSources; the old delegation test no longer has a subject.)

    /**
     * [T-brand-single-entry] Every surface must call the ONE resolver entry with
     * the same shape. This bug shipped because three call sites assembled their
     * own arguments: the top bar passed null and worked, the picker passed the
     * provider type and produced nothing but fallbacks. A new call site that
     * reintroduces a per-site variant fails here.
     */
    @Test
    fun everyCallSiteUsesTheSingleEntryPoint() {
        val files = listOf(
            // [T-chat-screen-sections] 1.16 folded the top bar back into ChatScreen.kt.
            "ui/chat/ChatScreen.kt",
            "ui/chat/ChatModelPickerSheet.kt",
            "ui/settings/ProviderDetailScreen.kt",
        )
        for (f in files) {
            val source = com.openminis.app.ProductionSources.read(f)
            val calls = Regex("ModelBrandResolver\\.resolve\\(([^)]*)\\)", RegexOption.DOT_MATCHES_ALL)
                .findAll(source).map { it.groupValues[1] }.toList()
            assertTrue("$f should resolve brand icons", calls.isNotEmpty())
            for (args in calls) {
                // resolve(modelId) or resolve(modelId, displayName) — never a
                // provider type in first position.
                assertTrue(
                    "$f passes an unexpected argument list: resolve(${args.trim()})",
                    !args.contains("providerType"),
                )
            }
        }
    }
}
