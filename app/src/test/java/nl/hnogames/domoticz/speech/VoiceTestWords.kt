package nl.hnogames.domoticz.speech

/** English number words and units for the voice tests. */
object VoiceTestWords {
    val words = VoiceNumberWords(
        ones = listOf(
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
            "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
        ),
        tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"),
        hundred = setOf("hundred"),
        point = setOf("point"),
        half = setOf("half"),
        and = setOf("and"),
        minus = setOf("minus"),
    )
    val units = VoiceUnits(setOf("%", "percent"), setOf("°", "degrees", "degree"))
}
