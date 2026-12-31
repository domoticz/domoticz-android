package nl.hnogames.domoticz.utils

/**
 * Whether a text can be stored in a user variable of a type: "0" integer, "1" float, "3" date, "4" time, others text.
 * A date is day/month/year and must be one of the calendar, a time is hours:minutes: what Domoticz takes.
 */
object VariableInput {
    private val DATE = Regex("""(\d{1,2})/(\d{1,2})/(\d{1,4})""")
    private val TIME = Regex("""(\d{1,2}):(\d{1,2})""")

    @JvmStatic
    fun isValid(input: String, type: String?): Boolean = when (type) {
        "0" -> input.toIntOrNull() != null
        "1" -> input.toFloatOrNull() != null
        "3" -> isDate(input)
        "4" -> isTime(input)
        else -> true
    }

    private fun isDate(input: String): Boolean {
        val (day, month, year) = DATE.matchEntire(input)?.destructured ?: return false
        val leap = year.toInt() % 4 == 0 && (year.toInt() % 100 != 0 || year.toInt() % 400 == 0)
        val days = when (month.toInt()) {
            2 -> if (leap) 29 else 28
            4, 6, 9, 11 -> 30
            in 1..12 -> 31
            else -> return false
        }
        return day.toInt() in 1..days
    }

    private fun isTime(input: String): Boolean {
        val (hour, minute) = TIME.matchEntire(input)?.destructured ?: return false
        return input.length <= 5 && hour.toInt() < 24 && minute.toInt() < 60
    }
}
