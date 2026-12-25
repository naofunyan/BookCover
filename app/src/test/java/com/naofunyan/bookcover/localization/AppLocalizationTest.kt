package com.naofunyan.bookcover.localization

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppLocalizationTest {

    @Test
    fun `optionForCode normalizes case and falls back to SYSTEM`() {
        assertEquals("EN", AppLocalization.optionForCode("en").code)
        assertEquals("VI", AppLocalization.optionForCode("vi").code)
        assertEquals("SYSTEM", AppLocalization.optionForCode("system").code)
        assertEquals("SYSTEM", AppLocalization.optionForCode("unknown").code)
    }

    @Test
    fun `resolveLocale maps supported and future language codes`() {
        val expectedVi = Locale.forLanguageTag("vi")
        val expectedEs = Locale.forLanguageTag("es")
        assertEquals(Locale.US, AppLocalization.resolveLocale("EN"))
        assertEquals(expectedVi, AppLocalization.resolveLocale("VI"))
        assertEquals(Locale.JAPANESE, AppLocalization.resolveLocale("JA"))
        assertEquals(Locale.SIMPLIFIED_CHINESE, AppLocalization.resolveLocale("ZH-CN"))
        assertEquals(Locale.TRADITIONAL_CHINESE, AppLocalization.resolveLocale("ZH-TW"))
        assertEquals(Locale.GERMAN, AppLocalization.resolveLocale("DE"))
        assertEquals(Locale.FRENCH, AppLocalization.resolveLocale("FR"))
        assertEquals(expectedEs, AppLocalization.resolveLocale("ES"))
    }

    @Test
    fun `resolveEffectiveLanguageCode returns uppercase ISO language without crashing`() {
        assertEquals("EN", AppLocalization.resolveEffectiveLanguageCode("EN"))
        assertEquals("EN", AppLocalization.resolveEffectiveLanguageCode("en"))
        assertEquals("VI", AppLocalization.resolveEffectiveLanguageCode("VI"))
        assertEquals("VI", AppLocalization.resolveEffectiveLanguageCode("vi"))
        val systemCode = AppLocalization.resolveEffectiveLanguageCode("SYSTEM")
        assertTrue(systemCode.isNotBlank() && systemCode == systemCode.uppercase(Locale.US))
    }
}
