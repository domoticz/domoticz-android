package nl.hnogames.domoticz.ui.triggers

import com.google.android.gms.maps.model.LatLng

/** One change the user asks for on the edit screen. */
sealed class TriggerEdit {
    data class Rename(val name: String) : TriggerEdit()
    data class Link(val idx: Int, val name: String?, val scene: Boolean, val password: String?, val value: String?) : TriggerEdit() {
        /** Never prints the password. */
        override fun toString(): String = "Link(idx=$idx, name=$name, scene=$scene, password=${if (password == null) "null" else "***"}, value=$value)"
    }
    object Unlink : TriggerEdit()
    data class SetLevel(val value: String?) : TriggerEdit()
    data class SetPassword(val password: String?) : TriggerEdit() {
        /** Never prints the password. */
        override fun toString(): String = "SetPassword(password=${if (password == null) "null" else "***"})"
    }
    data class SetEnabled(val enabled: Boolean) : TriggerEdit()
    data class SetRadius(val radius: Int) : TriggerEdit()
    data class SetLocation(val latLng: LatLng) : TriggerEdit()
    data class MoveToActiveServer(val serverId: String?, val serverName: String?) : TriggerEdit()
}

/** Why an edit was refused. */
enum class TriggerRefusal { BLANK_NAME, SERVER_MISSING, NO_DEVICE, BAD_RADIUS, NO_SERVER,

    /** A beacon is monitored under its name, so another beacon may not have it. */
    DUPLICATE_NAME,

    /** Routines took the place of the lists. */
    LISTS_CLOSED }

/** What the screen has to do besides showing the new draft. */
sealed class TriggerEffect {
    object None : TriggerEffect()

    /** Enabling needs a device: open the device picker. */
    object RequestLink : TriggerEffect()

    data class Refused(val reason: TriggerRefusal) : TriggerEffect()
}

/** Pure rules of the trigger edit screen. */
object TriggerEditReducer {
    data class Result(val draft: TriggerDraft, val effect: TriggerEffect = TriggerEffect.None)

    /**
     * Applies [edit] to [draft]. [serverMissing]: the entry's server is no longer configured; enabling and linking are refused then,
     * only [TriggerEdit.MoveToActiveServer] gets the entry out of that state. A refused or pointless edit returns [draft] unchanged.
     * [inRoutine]: a routine does the work of the trigger, so it can be enabled without a device.
     */
    fun reduce(draft: TriggerDraft, edit: TriggerEdit, serverMissing: Boolean = false, inRoutine: Boolean = false): Result = when (edit) {
        is TriggerEdit.Rename ->
            if (edit.name.isBlank()) refuse(draft, TriggerRefusal.BLANK_NAME) else Result(draft.copy(name = edit.name.trim()))

        is TriggerEdit.Link -> when {
            serverMissing -> refuse(draft, TriggerRefusal.SERVER_MISSING)
            edit.idx <= 0 -> refuse(draft, TriggerRefusal.NO_DEVICE)
            else -> {
                val sameDevice = edit.idx == draft.deviceIdx && edit.scene == draft.isSceneOrGroup
                Result(
                    draft.copy(
                        deviceIdx = edit.idx,
                        deviceName = edit.name.orEmpty(),
                        isSceneOrGroup = edit.scene,
                        password = if (sameDevice && edit.password == null) draft.password else edit.password.orEmpty(),
                        value = if (sameDevice) edit.value ?: draft.value else edit.value,
                        enabled = true,
                    )
                )
            }
        }

        TriggerEdit.Unlink -> Result(unlinked(draft))

        is TriggerEdit.SetLevel -> if (draft.hasDevice) Result(draft.copy(value = edit.value)) else Result(draft)

        is TriggerEdit.SetPassword -> Result(draft.copy(password = edit.password.orEmpty()))

        is TriggerEdit.SetEnabled -> when {
            !edit.enabled -> Result(draft.copy(enabled = false))
            serverMissing -> refuse(draft, TriggerRefusal.SERVER_MISSING)
            !draft.hasDevice && !inRoutine -> Result(draft, TriggerEffect.RequestLink)
            else -> Result(draft.copy(enabled = true))
        }

        is TriggerEdit.SetRadius ->
            if (edit.radius !in TriggerRadius.RANGE) refuse(draft, TriggerRefusal.BAD_RADIUS) else Result(draft.copy(radius = edit.radius))

        is TriggerEdit.SetLocation -> Result(draft.copy(latLng = edit.latLng))

        is TriggerEdit.MoveToActiveServer ->
            // a blank id would leave the entry without a server
            if (edit.serverId.isNullOrBlank()) refuse(draft, TriggerRefusal.NO_SERVER) else
                Result(unlinked(draft).copy(serverId = edit.serverId, serverName = edit.serverName))
    }

    private fun unlinked(d: TriggerDraft) =
        d.copy(deviceIdx = 0, deviceName = "", isSceneOrGroup = false, value = null, password = "", enabled = false)

    private fun refuse(d: TriggerDraft, why: TriggerRefusal) = Result(d, TriggerEffect.Refused(why))
}
