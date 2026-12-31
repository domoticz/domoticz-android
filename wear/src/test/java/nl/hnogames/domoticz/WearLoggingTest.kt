package nl.hnogames.domoticz

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What only a watch could show otherwise. */
class WearLoggingTest {
    private fun source(path: String) = File("src/main/java/nl/hnogames/domoticz/$path").readText()

    /** A message and a parsed device hold names and values. */
    @Test
    fun theLogsHoldNoMessagesOrDevices() {
        val files = File("src/main").walk().filter { it.isFile && (it.extension == "java" || it.extension == "kt") }.toList()
        assertTrue(files.size > 10)
        // a value by itself; its size, its length or its path says nothing
        val value = Regex(
            "\\b(text|data|rawData|sendData|message|messageEvent|json|switches|device|devices|e|ex|error)\\b" +
                "(?!\\.(getClass\\(\\)|getPath\\(\\)|size\\(\\)|length\\b))",
        )
        val told = Regex("getMessage\\(\\)|getData\\(\\)|getDisplayName")
        files.forEach { file ->
            val code = file.readText()
            assertFalse(file.name, "printStackTrace" in code)
            Regex("(\\bLog\\.[a-z]+|\\bprintln)\\(.*?\\)[ \t]*;?[ \t]*\r?$", setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL))
                .findAll(code).forEach { call ->
                    val values = call.value.substringAfter('(').replace(Regex("\"(\\\\.|[^\"\\\\])*\""), "\"\"")
                    assertFalse("${file.name}: ${call.value}", value.containsMatchIn(values) || told.containsMatchIn(values))
                }
        }
    }

    @Test
    fun theFailedSendIsToldOnTheMainThread() {
        assertTrue(Regex("runOnUiThread\\(\\(\\) ->\\s+Toast\\.makeText").containsMatchIn(source("app/DomoticzActivity.java")))
    }
}
