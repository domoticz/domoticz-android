package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticz.permissions.LocalNetwork

/** Pure: what is wrong with a server form, as codes. Duplicate names are refused by the save itself. */
object ServerDraftValidator {
    enum class Field { NAME, REMOTE_ADDRESS, REMOTE_PORT, LOCAL_ADDRESS, LOCAL_PORT }

    enum class Code {
        MISSING,
        INVALID,

        /** Another server has the name; only a save can tell. */
        DUPLICATE,

        /** A warning: the login travels unencrypted over the internet. */
        HTTP_PUBLIC,
    }

    data class Issue(val field: Field, val code: Code) {
        val blocks: Boolean get() = code != Code.HTTP_PUBLIC
    }

    /**
     * [stored] is the draft as loaded: what was not edited since is not judged for its form. With [homeMayStay] a home
     * address that was stored incomplete and is still as it was is let through, so that it does not block other changes.
     */
    fun validate(draft: ServerDraft, stored: ServerDraft? = null, homeMayStay: Boolean = true): List<Issue> {
        val issues = mutableListOf<Issue>()
        if (draft.name.isBlank()) issues += Issue(Field.NAME, Code.MISSING)
        check(draft.remote, stored?.remote, Field.REMOTE_ADDRESS, Field.REMOTE_PORT, issues)
        if (draft.localDiffers) {
            val home = mutableListOf<Issue>()
            check(draft.local, stored?.local, Field.LOCAL_ADDRESS, Field.LOCAL_PORT, home)
            val untouched = homeMayStay && stored?.localDiffers == true &&
                draft.local.url == stored.local.url && draft.local.port == stored.local.port
            issues += if (untouched) home.filter { it.code != Code.MISSING } else home
        }
        return issues
    }

    private fun check(endpoint: Endpoint, stored: Endpoint?, address: Field, port: Field, issues: MutableList<Issue>) {
        val url = endpoint.url.trim()
        if (url.isEmpty()) issues += Issue(address, Code.MISSING)
        else if (endpoint.url != stored?.url && !isHost(url)) issues += Issue(address, Code.INVALID)
        else if (!endpoint.secure && !isHome(url)) issues += Issue(address, Code.HTTP_PUBLIC)

        val number = endpoint.port.trim()
        if (number.isEmpty()) issues += Issue(port, Code.MISSING)
        else if (endpoint.port != stored?.port && ServerAddressParser.port(number) == null) issues += Issue(port, Code.INVALID)
    }

    /** A host and nothing else, as the address parser stores it. */
    private fun isHost(url: String): Boolean {
        val address = (ServerAddressParser.parse(url) as? ServerAddressParser.Result.Ok)?.address ?: return false
        return address.host == url
    }

    private fun isHome(url: String): Boolean {
        val host = LocalNetwork.hostOf(url) ?: return true
        return LocalNetwork.isLocalLiteralOrName(host)
    }
}
