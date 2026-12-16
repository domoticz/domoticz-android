package nl.hnogames.domoticz.ui.energy

import android.content.Context
import android.content.res.Resources
import androidx.annotation.DrawableRes

/** Finds the drawable of a Domoticz energy icon name: the first of [EnergyIcons.candidates] that exists. */
object EnergyIconRes {
    @DrawableRes
    @JvmStatic
    fun resolve(context: Context, name: String?): Int {
        for (c in EnergyIcons.candidates(name)) {
            @Suppress("DiscouragedApi") // the icon is named by the server's settings
            val id = context.resources.getIdentifier(c, "drawable", context.packageName)
            if (id != 0 && isAppDrawable(context, id)) return id
        }
        return 0
    }

    private fun isAppDrawable(context: Context, id: Int): Boolean = try {
        context.resources.getResourceTypeName(id) == "drawable" &&
            context.resources.getResourcePackageName(id) == context.packageName
    } catch (e: Resources.NotFoundException) {
        false
    }
}
