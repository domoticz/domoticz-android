package nl.hnogames.domoticz.utils

import java.text.SimpleDateFormat

/** Whether a text can be stored in a user variable of a type: "0" integer, "1" float, "3" date, "4" time, others text. */
object VariableInput {
    @JvmStatic
    fun isValid(input: String, type: String?): Boolean = runCatching {
        when (type) {
            "0" -> input.toInt()
            "1" -> input.toFloat()
            "3" -> SimpleDateFormat("dd/MM/yyyy").parse(input)
            "4" -> SimpleDateFormat("HH:mm").parse(input)
        }
    }.isSuccess
}
