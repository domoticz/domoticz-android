package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticz.utils.WifiNetworks

/** Pure: the networks the form offers as home networks. */
object NetworkChoices {
    class Choice(val name: String, val connected: Boolean, val added: Boolean)

    /** The connected network first, then the nearby ones, each name once; [added] is the list of the form. */
    fun of(connectedRaw: String?, scanRaw: List<String?>, added: List<String>): List<Choice> {
        val seen = WifiNetworks.visible(connectedRaw, scanRaw) { raw ->
            SsidRules.clean(raw).takeIf { SsidRules.refusal(it, emptyList()) == null }
        }
        // names that differ in outer spaces alone are one network for the list of the form
        return (listOfNotNull(seen.connected) + seen.nearby).distinctBy { it.trim() }.map {
            Choice(it, it == seen.connected, SsidRules.refusal(it, added) == SsidRules.Refusal.DUPLICATE)
        }
    }
}
