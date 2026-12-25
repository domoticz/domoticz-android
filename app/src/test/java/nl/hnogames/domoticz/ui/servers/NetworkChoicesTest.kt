package nl.hnogames.domoticz.ui.servers

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkChoicesTest {
    private fun names(choices: List<NetworkChoices.Choice>) = choices.map { it.name }

    @Test fun theConnectedNetworkComesFirstAndTheOthersAreSorted() {
        val choices = NetworkChoices.of("\"Home\"", listOf("shed", "Home", "Attic"), emptyList())
        assertEquals(listOf("Home", "Attic", "shed"), names(choices))
        assertEquals(listOf(true, false, false), choices.map { it.connected })
    }

    @Test fun eachNameIsThereOnceAndUnusableOnesAreNot() {
        val scan = listOf("A", "\"A\"", "A ", "", "   ", null, "<unknown ssid>", "\"<unknown ssid>\"")
        assertEquals(listOf("A"), names(NetworkChoices.of("<unknown ssid>", scan, emptyList())))
    }

    @Test fun quotesInsideANameStay() {
        assertEquals(listOf("Bob\"s"), names(NetworkChoices.of(null, listOf("\"Bob\"s\""), emptyList())))
    }

    @Test fun networksOfTheListAreMarked() {
        val choices = NetworkChoices.of("Home", listOf("Attic", "Shed"), listOf("Home", "\"Shed\""))
        assertEquals(listOf(true, false, true), choices.map { it.added })
    }

    @Test fun nothingSeenGivesNothing() {
        assertEquals(emptyList<String>(), names(NetworkChoices.of(null, emptyList(), listOf("Home"))))
    }
}
