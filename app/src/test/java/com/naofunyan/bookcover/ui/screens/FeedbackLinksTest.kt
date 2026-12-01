package com.naofunyan.bookcover.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class FeedbackLinksTest {

    @Test
    fun `resolves per-language Google Form URL with English fallback`() {
        val sampleForms = mapOf(
            "EN" to "https://forms.gle/english",
            "VI" to "https://forms.gle/vietnamese",
            "ZH-TW" to "https://forms.gle/zh-tw"
        )

        assertEquals(
            "https://forms.gle/vietnamese",
            FeedbackLinks.resolveGoogleFormUrl("VI", sampleForms)
        )
        assertEquals(
            "https://forms.gle/english",
            FeedbackLinks.resolveGoogleFormUrl("JA", sampleForms)
        )
        assertEquals(
            "https://forms.gle/vietnamese",
            FeedbackLinks.resolveGoogleFormUrl("SYSTEM", sampleForms, Locale.forLanguageTag("vi-VN"))
        )
        assertEquals(
            "https://forms.gle/zh-tw",
            FeedbackLinks.resolveGoogleFormUrl("SYSTEM", sampleForms, Locale.forLanguageTag("zh-TW"))
        )
        assertNull(FeedbackLinks.resolveGoogleFormUrl("EN", mapOf("EN" to "")))
    }
}
