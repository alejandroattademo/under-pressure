package com.underpressure.app

import com.underpressure.app.data.BpCategory
import com.underpressure.app.ocr.DisplayParser
import com.underpressure.app.ocr.OcrToken
import com.underpressure.app.ocr.ParsedReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayParserTest {

    // Distribución típica del HEM-7120: SYS arriba, DIA al medio (ambos grandes), pulso abajo y más chico.
    private fun t(text: String, l: Float, top: Float, r: Float, b: Float) = OcrToken(text, l, top, r, b)

    private fun omron(sys: String, dia: String, pulse: String?, extra: List<OcrToken> = emptyList()): List<OcrToken> =
        listOfNotNull(
            t("SYS", 20f, 60f, 70f, 80f),
            t("mmHg", 20f, 85f, 80f, 100f),
            t(sys, 150f, 40f, 380f, 160f),
            t("DIA", 20f, 200f, 70f, 220f),
            t(dia, 230f, 190f, 380f, 310f),
            pulse?.let { t(it, 300f, 350f, 380f, 410f) },
            t("Pulse/min", 200f, 360f, 290f, 380f),
            t("OMRON", 120f, 480f, 260f, 510f),
        ) + extra

    @Test fun readsCleanDisplay() {
        val p = DisplayParser.parse(omron("128", "82", "70"))
        assertEquals(ParsedReading(128, 82, 70, true), p)
    }

    @Test fun fixesLookalikeLetters() {
        val p = DisplayParser.parse(omron("I2B", "B2", "7O"))
        assertEquals(128, p.sys)
        assertEquals(82, p.dia)
        assertEquals(70, p.pulse)
        assertTrue(p.confident)
    }

    @Test fun mergesSplitDigits() {
        val tokens = listOf(
            t("1", 150f, 40f, 190f, 160f),
            t("35", 230f, 40f, 380f, 160f),
            t("88", 230f, 190f, 380f, 310f),
            t("64", 300f, 350f, 380f, 410f),
        )
        assertEquals(ParsedReading(135, 88, 64, true), DisplayParser.parse(tokens))
    }

    @Test fun restoresMissingLeadingOne() {
        val p = DisplayParser.parse(omron("28", "82", "70"))
        assertEquals(128, p.sys)
        assertEquals(82, p.dia)
        assertFalse(p.confident)
    }

    @Test fun ignoresLabelsAndModelNumber() {
        val p = DisplayParser.parse(omron("117", "76", "68", listOf(t("HEM-7120", 100f, 520f, 260f, 545f))))
        assertEquals(ParsedReading(117, 76, 68, true), p)
    }

    @Test fun worksWithoutPulse() {
        val p = DisplayParser.parse(omron("142", "91", null))
        assertEquals(142, p.sys)
        assertEquals(91, p.dia)
        assertNull(p.pulse)
        assertTrue(p.confident)
    }

    @Test fun pulseSameSizeAsPressure() {
        // Arriba SYS, al medio DIA, abajo pulso, todos del mismo tamaño.
        val tokens = listOf(
            t("126", 100f, 20f, 300f, 120f),
            t("84", 160f, 140f, 300f, 240f),
            t("91", 160f, 260f, 300f, 360f),
        )
        assertEquals(ParsedReading(126, 84, 91, true), DisplayParser.parse(tokens))
    }

    @Test fun pulseHigherThanDiastolicStaysPulse() {
        val tokens = listOf(
            t("118", 100f, 20f, 300f, 120f),
            t("72", 160f, 140f, 300f, 240f),
            t("104", 200f, 270f, 300f, 330f),
        )
        assertEquals(ParsedReading(118, 72, 104, true), DisplayParser.parse(tokens))
    }

    @Test fun combinePrefersAgreement() {
        val seg = ParsedReading(131, 85, 70, false)
        val ml = ParsedReading(131, 85, null, false)
        assertEquals(ParsedReading(131, 85, 70, true), DisplayParser.combine(seg, ml))
    }

    @Test fun emptyWhenNothingNumeric() {
        assertEquals(ParsedReading.EMPTY, DisplayParser.parse(listOf(t("OMRON", 0f, 0f, 100f, 30f))))
    }

    @Test fun pickBestVotes() {
        val best = DisplayParser.pickBest(
            listOf(
                ParsedReading(128, 82, null, true),
                ParsedReading(126, 82, 70, true),
                ParsedReading(128, 82, 70, true),
                ParsedReading(null, 82, null, false),
            ),
        )
        assertEquals(ParsedReading(128, 82, 70, true), best)
    }

    @Test fun categories() {
        // Consenso Argentino de Hipertensión Arterial 2025
        assertEquals(BpCategory.NORMAL, BpCategory.of(118, 76))
        assertEquals(BpCategory.NORMAL, BpCategory.of(129, 79))
        assertEquals(BpCategory.BORDERLINE, BpCategory.of(130, 78))
        assertEquals(BpCategory.BORDERLINE, BpCategory.of(118, 84))
        assertEquals(BpCategory.STAGE1, BpCategory.of(145, 85))
        assertEquals(BpCategory.STAGE1, BpCategory.of(128, 92))
        assertEquals(BpCategory.STAGE2, BpCategory.of(162, 95))
        assertEquals(BpCategory.STAGE2, BpCategory.of(150, 101))
        assertEquals(BpCategory.SEVERE, BpCategory.of(185, 100))
        assertEquals(BpCategory.SEVERE, BpCategory.of(170, 112))
    }
}
