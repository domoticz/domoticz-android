package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind

/**
 * Applies one [TriggerEdit] to a stored entry: loads the entry fresh, runs [TriggerEditReducer], and saves through
 * [TriggerRepository]. The hub, the edit sheet and the add flow all change entries only through this.
 */
class TriggerEntryEditor(
    private val repo: TriggerRepository,
    /** True when a routine holds the source, so it may be on without a device of its own. */
    private val inRoutine: (TriggerKind, String) -> Boolean = { _, _ -> false },
) {
    sealed class Outcome {
        /** Saved; [draft] is what is stored now. */
        data class Saved(val draft: TriggerDraft) : Outcome()

        /** Nothing changed and nothing to save (for example the draft was already like that). */
        data class Unchanged(val draft: TriggerDraft) : Outcome()

        /** Enabling needs a device: start the link chain. */
        object NeedsLink : Outcome()

        data class Refused(val reason: TriggerRefusal) : Outcome()

        /** The entry no longer exists. */
        object Gone : Outcome()
    }

    fun apply(kind: TriggerKind, key: TriggerKey, edit: TriggerEdit): Outcome {
        if (repo.listsClosed) return Outcome.Refused(TriggerRefusal.LISTS_CLOSED)
        val rows = repo.rows(kind)
        val row = rows.firstOrNull { it.draft.key == key } ?: return Outcome.Gone
        if (kind == TriggerKind.BEACON && edit is TriggerEdit.Rename &&
            TriggerValidation.isDuplicateBeaconName(rows.filter { it.draft.key != key }.map { it.draft.name }, edit.name)
        ) return Outcome.Refused(TriggerRefusal.DUPLICATE_NAME)
        // a voice name is a phrase the matcher answers to: it may not be another entry's phrase or name
        if (kind == TriggerKind.SPEECH && edit is TriggerEdit.Rename &&
            TriggerAddVoice.nameTaken(rows, edit.name, key, repo.speechNormalize)
        ) return Outcome.Refused(TriggerRefusal.DUPLICATE_NAME)
        val result = TriggerEditReducer.reduce(
            row.draft, edit, row.serverMissing, row.draft.runId?.let { inRoutine(kind, it) } == true,
        )
        return when (val e = result.effect) {
            TriggerEffect.RequestLink -> Outcome.NeedsLink
            is TriggerEffect.Refused -> Outcome.Refused(e.reason)
            TriggerEffect.None ->
                if (result.draft == row.draft) Outcome.Unchanged(row.draft)
                else if (repo.update(kind, key, result.draft)) Outcome.Saved(result.draft) else Outcome.Gone
        }
    }

    /** Applies a finished link chain: the device, its level and its password in one write. */
    fun link(kind: TriggerKind, key: TriggerKey, r: LinkResult): Outcome =
        apply(kind, key, TriggerEdit.Link(r.idx, r.name, r.isSceneOrGroup, r.password, r.value))
}
