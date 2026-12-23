package com.example.freestride

import com.example.freestride.util.FormatUtils
import com.example.freestride.util.LanguageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationCompletenessTest {

    private val placeholderRegex = Regex("""%(?:\d+\$)?[sd]""")

    private fun resolveResDir(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate src/main/res from ${File(".").absolutePath}")
    }

    private fun parseStrings(file: File): Pair<Map<String, Pair<String, Boolean>>, Set<String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val strings = mutableMapOf<String, Pair<String, Boolean>>()
        val plurals = mutableSetOf<String>()

        val stringNodes = doc.getElementsByTagName("string")
        for (i in 0 until stringNodes.length) {
            val el = stringNodes.item(i) as Element
            val name = el.getAttribute("name")
            val translatable = el.getAttribute("translatable") != "false"
            strings[name] = el.textContent to translatable
        }

        val pluralNodes = doc.getElementsByTagName("plurals")
        for (i in 0 until pluralNodes.length) {
            val el = pluralNodes.item(i) as Element
            plurals.add(el.getAttribute("name"))
        }
        return strings to plurals
    }

    @Test
    fun all50LocaleFilesContainEveryTranslatableKeyAndMatchingPlaceholders() {
        val resDir = resolveResDir()
        val defaultFile = File(resDir, "values/strings.xml")
        assertTrue("Default values/strings.xml missing", defaultFile.exists())

        val (defaultStrings, defaultPlurals) = parseStrings(defaultFile)
        val translatableKeys = defaultStrings.filterValues { it.second }.keys
        assertEquals(50, LanguageManager.REQUIRED_50_QUALIFIERS.size)

        val failures = mutableListOf<String>()
        for (qual in LanguageManager.REQUIRED_50_QUALIFIERS) {
            val localeFile = File(resDir, "values-$qual/strings.xml")
            if (!localeFile.exists()) {
                failures.add("Missing values-$qual/strings.xml")
                continue
            }
            val rawText = localeFile.readText(Charsets.UTF_8)
            if (rawText.contains("System.Xml")) {
                failures.add("Corrupted System.Xml artifact in values-$qual/strings.xml")
            }
            if (rawText.contains("&amp;amp;")) {
                failures.add("Double-escaped &amp;amp; in values-$qual/strings.xml")
            }

            val (locStrings, locPlurals) = parseStrings(localeFile)
            val missingStrings = translatableKeys - locStrings.keys
            val missingPlurals = defaultPlurals - locPlurals
            if (missingStrings.isNotEmpty()) {
                failures.add("values-$qual missing strings: $missingStrings")
            }
            if (missingPlurals.isNotEmpty()) {
                failures.add("values-$qual missing plurals: $missingPlurals")
            }

            for (key in translatableKeys.intersect(locStrings.keys)) {
                val expectedArgs = placeholderRegex.findAll(defaultStrings[key]!!.first).map { it.value }.sorted().toList()
                val actualArgs = placeholderRegex.findAll(locStrings[key]!!.first).map { it.value }.sorted().toList()
                if (expectedArgs != actualArgs) {
                    failures.add("values-$qual key '$key' placeholder mismatch: expected $expectedArgs, got $actualArgs")
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun coreLocalesHaveGenuineTranslationsWithNoEnglishLeaks() {
        val resDir = resolveResDir()
        val (defaultStrings, _) = parseStrings(File(resDir, "values/strings.xml"))
        val coreLocales = listOf("es", "de", "fr", "ar", "he", "iw", "hu", "ru", "ja", "zh-rCN")
        val checkedKeys = listOf(
            "label_units",
            "label_moving_time",
            "label_elev_gain",
            "profile_offline_account_desc",
            "onboarding_sso_desc",
            "gear_empty_desc",
            "privacy_zones_empty_desc",
            "drive_consent_desc",
            "chart_empty_altitude"
        )
        val leaks = mutableListOf<String>()
        for (qual in coreLocales) {
            val file = File(resDir, "values-$qual/strings.xml")
            assertTrue("Missing $file", file.exists())
            val raw = file.readText(Charsets.UTF_8)
            assertFalse("Double-escaped &amp;amp; in values-$qual", raw.contains("&amp;amp;"))
            val (locStrings, _) = parseStrings(file)
            for (k in checkedKeys) {
                val expectedEn = defaultStrings[k]?.first ?: continue
                val actual = locStrings[k]?.first ?: run {
                    leaks.add("values-$qual missing $k")
                    continue
                }
                if (actual == expectedEn) {
                    leaks.add("values-$qual key '$k' leaked English: '$actual'")
                }
            }
        }
        assertTrue(leaks.joinToString("\n"), leaks.isEmpty())
    }

    @Test
    fun formatUtilsRespectsLocaleSeparatorsWithoutCrashing() {
        val usDist = FormatUtils.formatDistance(5_250.0, useMiles = false, locale = Locale.US)
        assertTrue("Expected '.' in US format: $usDist", usDist.contains("5.25"))

        val deDist = FormatUtils.formatDistance(5_250.0, useMiles = false, locale = Locale.GERMANY)
        assertTrue("Expected ',' in German format: $deDist", deDist.contains("5,25"))

        val locales = listOf(Locale.US, Locale.GERMANY, Locale.forLanguageTag("ar"), Locale.JAPAN, Locale.forLanguageTag("ru"))
        for (loc in locales) {
            assertFalse(FormatUtils.formatDistance(12_345.0, false, locale = loc).isBlank())
            assertFalse(FormatUtils.formatElevation(450.0, false, locale = loc).isBlank())
            assertFalse(FormatUtils.formatSpeed(18.4, false, locale = loc).isBlank())
            assertFalse(FormatUtils.formatShortDate(1_760_000_000_000L, locale = loc).isBlank())
        }
    }
}
