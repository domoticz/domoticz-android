package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** What happens to a stored password. The value never shows in [toString]. */
sealed class Password {
    object Keep : Password() {
        override fun toString() = "Keep"
    }

    object Clear : Password() {
        override fun toString() = "Clear"
    }

    data class Set(val value: String) : Password() {
        override fun toString() = "Set(***)"
    }

    /** The password to store, or to log in with, when [stored] is what is there now. */
    fun resolve(stored: String?): String = when (this) {
        Keep -> stored.orEmpty()
        Clear -> ""
        is Set -> value
    }
}

/** How the app signs in to a server. A new way is another value here, with its own fields in the form. */
enum class SignInMethod { PASSWORD }

/** One address with its login. [url] is the host only, an IPv6 one in brackets; [directory] has no outer slashes. */
data class Endpoint(
    val url: String = "",
    val port: String = "",
    val secure: Boolean = false,
    val directory: String = "",
    val username: String = "",
    val password: Password = Password.Keep,
    val signIn: SignInMethod = SignInMethod.PASSWORD,
) {
    /** Switches HTTPS; the port follows only while it is empty or still the default of the other one. */
    fun withSecure(on: Boolean): Endpoint {
        val follows = port.isEmpty() || port == defaultPort(!on)
        return copy(secure = on, port = if (follows) defaultPort(on) else port)
    }

    /** Takes over what a typed or pasted address names; a part it does not name stays. */
    fun withAddress(address: ServerAddress): Endpoint {
        var next = address.secure?.let { withSecure(it) } ?: this
        // a full URL without a port means the port of its scheme, as in a browser
        val named = address.port ?: address.secure?.let { if (it) 443 else 80 }
        if (named != null) next = next.copy(port = named.toString())
        return next.copy(
            url = address.host,
            directory = address.directory ?: next.directory,
            username = address.username ?: next.username,
            password = address.password?.let { Password.Set(it) } ?: next.password,
        )
    }

    override fun toString() = "Endpoint(url=${url.substringAfterLast('@')}, port=$port, secure=$secure, " +
        "directory=${directory.substringAfterLast('@')}, username=$username, password=$password)"

    companion object {
        fun defaultPort(secure: Boolean): String = if (secure) "443" else "8080"
    }
}

/**
 * The server form. [remote] is the address of the first card; [local] the one used at home when [localDiffers].
 */
data class ServerDraft(
    val name: String = "",
    val remote: Endpoint = Endpoint(secure = true),
    val localDiffers: Boolean = false,
    val local: Endpoint = Endpoint(),
    val useOnlyLocal: Boolean = false,
    val ssids: List<String> = emptyList(),
) {
    /**
     * Writes the edited fields into [copy], a copy of the server the draft was made from (see [ServerUtil.copyOf]), and
     * returns it. What the form does not show (id, enabled, authentication methods) stays.
     */
    fun applyTo(copy: ServerInfo): ServerInfo {
        val wasDifferent = copy.getIsLocalServerAddressDifferent()
        val remoteBefore = remoteOf(copy)
        val passwordBefore = copy.remoteServerPassword

        copy.serverName = typed(name, copy.serverName)
        copy.remoteServerUrl = typed(remote.url, copy.remoteServerUrl)
        copy.remoteServerPort = typed(remote.port, copy.remoteServerPort)
        copy.remoteServerSecure = remote.secure
        copy.remoteServerDirectory = typed(remote.directory, copy.remoteServerDirectory)
        when (remote.signIn) {
            SignInMethod.PASSWORD -> {
                copy.remoteServerUsername = typed(remote.username, copy.remoteServerUsername)
                copy.remoteServerPassword = remote.password.resolve(copy.remoteServerPassword)
            }
        }
        copy.setIsLocalServerAddressDifferent(localDiffers)
        copy.useOnlyLocal = useOnlyLocal

        if (localDiffers) {
            copy.localServerUrl = typed(local.url, copy.localServerUrl)
            copy.localServerPort = typed(local.port, copy.localServerPort)
            copy.localServerSecure = local.secure
            copy.localServerDirectory = typed(local.directory, copy.localServerDirectory)
            when (local.signIn) {
                SignInMethod.PASSWORD -> {
                    copy.localServerUsername = typed(local.username, copy.localServerUsername)
                    copy.localServerPassword = local.password.resolve(copy.localServerPassword)
                }
            }
        } else if (wasDifferent || remoteOf(copy) != remoteBefore || copy.remoteServerPassword != passwordBefore) {
            // only then: an untouched server keeps its local fields, which "always use this address" reads
            copy.setLocalSameAddressAsRemote()
        }

        if (ssids.toSet() != copy.localServerSsid.orEmpty()) copy.setLocalServerSsid(LinkedHashSet(ssids))
        return copy
    }

    private fun remoteOf(server: ServerInfo): Endpoint = Endpoint(
        server.remoteServerUrl.orEmpty(), server.remoteServerPort.orEmpty(), server.remoteServerSecure,
        server.remoteServerDirectory.orEmpty(), server.remoteServerUsername.orEmpty(),
    )

    private fun typed(field: String, stored: String?): String = ServerUtil.typedValue(field, stored.orEmpty())

    companion object {
        /** An empty form for a new server. */
        fun create(): ServerDraft = ServerDraft(
            remote = Endpoint(port = Endpoint.defaultPort(true), secure = true),
            local = Endpoint(port = Endpoint.defaultPort(false)),
        )

        fun from(server: ServerInfo): ServerDraft = ServerDraft(
            name = server.serverName.orEmpty(),
            remote = Endpoint(
                server.remoteServerUrl.orEmpty(), server.remoteServerPort.orEmpty(), server.remoteServerSecure,
                server.remoteServerDirectory.orEmpty(), server.remoteServerUsername.orEmpty(),
            ),
            localDiffers = server.getIsLocalServerAddressDifferent(),
            local = Endpoint(
                server.localServerUrl.orEmpty(), server.localServerPort.orEmpty(), server.localServerSecure,
                server.localServerDirectory.orEmpty(), server.localServerUsername.orEmpty(),
            ),
            useOnlyLocal = server.useOnlyLocal,
            ssids = server.localServerSsid?.filterNotNull().orEmpty(),
        )
    }
}
