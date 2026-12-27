package nl.hnogames.domoticz.ui.message

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Messages go through [AppMessages]. The car has toasts of its own, which this does not match. */
class MessageCallScanTest {
    private val call = Regex("""\b(Toast\s*\.\s*makeText|Snackbar\s*\.\s*make)\b""")
    private val allowed = setOf("AppMessages.kt")

    @Test
    fun noToastOrSnackbarIsMadeElsewhere() {
        val found = File("src/main/java").walk()
            .filter { (it.extension == "java" || it.extension == "kt") && it.name !in allowed }
            .filter { file ->
                val code = file.readLines().filterNot { it.trim().startsWith("//") || it.trim().startsWith("*") }
                call.containsMatchIn(code.joinToString("\n"))
            }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
