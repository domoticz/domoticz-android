package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.ui.dialog.DevicePickerResult

/** Where the device link chain stands: pick a device, then a level (selector), then a password (protected device). */
enum class LinkStep { IDLE, PICK_DEVICE, PICK_LEVEL, PICK_PASSWORD }

/**
 * State of one device link chain. Nothing is written until the chain completes. Holds no password: the password is the
 * last step and goes straight into [LinkResult]. [target] says what is being linked (an opaque text of the screen).
 * Plain values only, so it fits a Bundle or SavedStateHandle.
 */
data class LinkChainState(
    val step: LinkStep = LinkStep.IDLE,
    val target: String? = null,
    val deviceIdx: Int = 0,
    val deviceName: String = "",
    val isSceneOrGroup: Boolean = false,
    val isProtected: Boolean = false,
    val levelNames: List<String> = emptyList(),
    val level: String? = null,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        K_STEP to step.name, K_TARGET to target, K_IDX to deviceIdx, K_NAME to deviceName, K_SCENE to isSceneOrGroup,
        K_PROTECTED to isProtected, K_LEVELS to levelNames.toTypedArray(), K_LEVEL to level,
    )

    companion object {
        private const val K_STEP = "step"
        private const val K_TARGET = "target"
        private const val K_IDX = "idx"
        private const val K_NAME = "name"
        private const val K_SCENE = "scene"
        private const val K_PROTECTED = "protected"
        private const val K_LEVELS = "levels"
        private const val K_LEVEL = "level"

        /** Reads a map written by [toMap]; anything missing or wrong falls back to an idle chain. */
        fun fromMap(m: Map<String, Any?>?): LinkChainState {
            if (m == null) return LinkChainState()
            val step = (m[K_STEP] as? String)?.let { n -> LinkStep.values().firstOrNull { it.name == n } } ?: return LinkChainState()
            @Suppress("UNCHECKED_CAST")
            val levels = when (val l = m[K_LEVELS]) {
                is Array<*> -> l.filterIsInstance<String>()
                is List<*> -> l.filterIsInstance<String>()
                else -> emptyList()
            }
            return LinkChainState(
                step, m[K_TARGET] as? String, (m[K_IDX] as? Number)?.toInt() ?: 0, m[K_NAME] as? String ?: "",
                m[K_SCENE] as? Boolean ?: false, m[K_PROTECTED] as? Boolean ?: false, levels, m[K_LEVEL] as? String,
            )
        }
    }
}

/** What a finished chain hands back. [password] null: the device asked for none. */
data class LinkResult(val target: String?, val idx: Int, val name: String, val isSceneOrGroup: Boolean, val value: String?, val password: String?) {
    /** Never prints the password. */
    override fun toString(): String =
        "LinkResult(target=$target, idx=$idx, name=$name, scene=$isSceneOrGroup, value=$value, password=${if (password == null) "null" else "***"})"
}

/** Pure steps of the chain. A step that arrives out of order is ignored (the state comes back unchanged). */
object TriggerLinkChain {
    /** What one step gives: the next state, or the finished result (the chain is idle again then). */
    sealed class Step {
        data class Continue(val state: LinkChainState) : Step()
        data class Done(val result: LinkResult) : Step()
        data class Ignored(val state: LinkChainState) : Step()
    }

    fun start(target: String?): LinkChainState = LinkChainState(LinkStep.PICK_DEVICE, target)

    fun cancel(): LinkChainState = LinkChainState()

    fun picked(s: LinkChainState, d: DevicePickerResult): Step {
        if (s.step != LinkStep.PICK_DEVICE) return Step.Ignored(s)
        val base = s.copy(
            deviceIdx = d.idx, deviceName = d.name, isSceneOrGroup = d.isSceneOrGroup, isProtected = d.isProtected,
            levelNames = d.levelNames, level = null,
        )
        return when {
            d.isSelector && d.levelNames.isNotEmpty() -> Step.Continue(base.copy(step = LinkStep.PICK_LEVEL))
            d.isProtected -> Step.Continue(base.copy(step = LinkStep.PICK_PASSWORD))
            else -> Step.Done(result(base, null))
        }
    }

    fun levelChosen(s: LinkChainState, index: Int): Step {
        if (s.step != LinkStep.PICK_LEVEL) return Step.Ignored(s)
        val level = s.levelNames.getOrNull(index) ?: return Step.Ignored(s)
        val base = s.copy(level = level)
        return if (s.isProtected) Step.Continue(base.copy(step = LinkStep.PICK_PASSWORD)) else Step.Done(result(base, null))
    }

    fun passwordEntered(s: LinkChainState, password: String): Step {
        if (s.step != LinkStep.PICK_PASSWORD) return Step.Ignored(s)
        return Step.Done(result(s, password))
    }

    private fun result(s: LinkChainState, password: String?) =
        LinkResult(s.target, s.deviceIdx, s.deviceName, s.isSceneOrGroup, s.level, password)
}

/** What a chain links: one stored entry, named by kind and key. Plain text, so it fits the chain state. */
object TriggerLinkTarget {
    private const val SEP = "|"

    /** "KIND|occurrence|id"; the id comes last because it may contain the separator. A null id is written empty. */
    fun encode(kind: nl.hnogames.domoticz.triggers.TriggerKind, key: TriggerKey): String =
        kind.name + SEP + key.occurrence + SEP + key.id.orEmpty()

    fun decode(text: String?): Pair<nl.hnogames.domoticz.triggers.TriggerKind, TriggerKey>? {
        if (text == null) return null
        val parts = text.split(SEP, limit = 3)
        if (parts.size != 3) return null
        val kind = nl.hnogames.domoticz.triggers.TriggerKind.values().firstOrNull { it.name == parts[0] } ?: return null
        val occurrence = parts[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        return kind to TriggerKey(parts[2].ifEmpty { null }, occurrence)
    }
}
