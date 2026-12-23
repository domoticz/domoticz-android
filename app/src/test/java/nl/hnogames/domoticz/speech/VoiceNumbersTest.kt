package nl.hnogames.domoticz.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class VoiceNumbersTest {
    private val w = VoiceTestWords.words

    /** Folds like the interpreter does and drops the fillers "a" and "the". */
    private fun p(text: String): BigDecimal? =
        VoiceNumbers.parse(VoiceText.tokens(VoiceText.fold(text, Locale.ENGLISH)).filter { it != "a" && it != "the" }, w)

    private fun n(s: String) = BigDecimal(s)

    @Test fun digits() {
        assertEquals(n("20"), p("20"))
        assertEquals(n("0"), p("0"))
        assertEquals(n("1000"), p("1000"))
        assertEquals(n("20.5"), p("20.5"))
        assertEquals(n("20.5"), p("20,5"))
        assertEquals(n("20.55"), p("20.55"))
        assertEquals(n("-18"), p("-18"))
        assertEquals(n("-0.5"), p("-0.5"))
    }

    @Test fun digitsThatDoNotFit() {
        assertNull(p("1,000"))
        assertNull(p("20.555"))
        assertNull(p("12345"))
        assertNull(p("1000.5"))
        assertNull(p("1001"))
        assertNull(p("20 5"))
        assertNull(p("-"))
        assertNull(p(""))
        assertNull(p("abc"))
    }

    @Test fun trailingZerosDoNotMatter() {
        assertEquals(n("20.5"), p("20.50"))
        assertEquals(n("20"), p("20.0"))
    }

    @Test fun words() {
        assertEquals(n("0"), p("zero"))
        assertEquals(n("5"), p("five"))
        assertEquals(n("19"), p("nineteen"))
        assertEquals(n("20"), p("twenty"))
        assertEquals(n("21"), p("twenty one"))
        assertEquals(n("99"), p("ninety nine"))
        assertEquals(n("100"), p("a hundred"))
        assertEquals(n("100"), p("one hundred"))
        assertEquals(n("-5"), p("minus five"))
        assertEquals(n("-21"), p("minus twenty one"))
    }

    @Test fun aMinusWordBeforeDigits() {
        assertEquals(n("-18"), p("minus 18"))
        assertEquals(n("-20.5"), p("minus 20,5"))
        assertNull(p("minus -18"))
        assertNull(p("minus 1001"))
        assertNull(p("minus 18 5"))
        assertNull(p("18 minus"))
        assertNull(VoiceNumbers.parse(listOf("minus", "18"), VoiceNumberWords.NONE))
    }

    @Test fun wordDecimals() {
        assertEquals(n("21.5"), p("twenty one point five"))
        assertEquals(n("20.25"), p("twenty point two five"))
        assertEquals(n("20.05"), p("twenty point zero five"))
        assertEquals(n("20.5"), p("twenty and a half"))
        assertEquals(n("20.5"), p("twenty half"))
        assertEquals(n("0.5"), p("zero point five"))
        assertEquals(n("-0.5"), p("minus zero point five"))
    }

    @Test fun wordsThatAreNotANumber() {
        assertNull(p("half"))
        assertNull(p("and a half"))
        assertNull(p("point five"))
        assertNull(p("minus"))
        assertNull(p("twenty point"))
        assertNull(p("twenty point one two three"))
        assertNull(p("twenty point twenty"))
        assertNull(p("twenty twenty"))
        assertNull(p("five five"))
        assertNull(p("twenty one half and"))
        assertNull(p("hundred and one"))
        assertNull(p("twenty and"))
        assertNull(p("twenty and and half"))
        assertNull(p("one hundred one"))
        assertNull(p("two hundred"))
        assertNull(p("lamp"))
    }

    @Test fun limits() {
        assertNull(VoiceNumbers.parse(List(7) { "one" }, w))
        assertEquals(6, VoiceNumbers.MAX_TOKENS)
        assertNull(VoiceNumbers.parse(listOf("twenty", "one", "point", "five", "five", "five", "five"), w))
        assertNull(p("twenty one point five five five"))
        assertEquals(n("-21.55"), VoiceNumbers.parse(listOf("minus", "twenty", "one", "point", "five", "five"), w))
    }

    @Test fun noWordsMeansDigitsOnly() {
        assertEquals(n("5"), VoiceNumbers.parse(listOf("5"), VoiceNumberWords.NONE))
        assertNull(VoiceNumbers.parse(listOf("five"), VoiceNumberWords.NONE))
    }
}
