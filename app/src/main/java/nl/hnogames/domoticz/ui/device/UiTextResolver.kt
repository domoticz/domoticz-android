package nl.hnogames.domoticz.ui.device

import android.content.Context

/** Resolves a [UiText] to the text to show. Android only, not covered by JVM tests. */
fun UiText.resolve(ctx: Context): CharSequence = when (this) {
    is UiText.Raw -> text
    is UiText.Res -> if (args.isEmpty()) ctx.getString(id) else ctx.getString(id, *args.toTypedArray())
    is UiText.Labeled -> "${label.resolve(ctx)}: ${value.resolve(ctx)}"
    is UiText.Join -> parts.joinToString(separator) { it.resolve(ctx) }
    is UiText.ArrayMapped -> {
        val keys = ctx.resources.getStringArray(keysRes)
        val names = ctx.resources.getStringArray(namesRes)
        val i = keys.indexOf(raw)
        if (i in names.indices) names[i] else raw
    }
}
