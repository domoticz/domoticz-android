package nl.hnogames.domoticz.ui.triggers.routine

import android.view.View
import android.widget.ImageView
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineColor
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.ui.device.color.ColorChipRow
import nl.hnogames.domoticz.ui.device.color.ColorNames
import nl.hnogames.domoticz.ui.device.color.ColorValue

/** The colour the row of this action shows, null for none (or one that cannot be read). */
val RoutineAction.swatch: ColorValue?
    get() = if (command == RoutineCommand.COLOR) RoutineColor.decode(color) else null

/** Shows [value] in the swatch of an `item_routine_editor_row`, or hides it. */
fun showSwatch(row: View, value: ColorValue?) {
    val view = row.findViewById<ImageView>(R.id.row_swatch)
    view.visibility = if (value == null) View.GONE else View.VISIBLE
    view.setImageDrawable(value?.let { ColorChipRow.dot(row, ColorChipRow.swatchColor(it)) })
    view.contentDescription = value?.let { row.context.getString(ColorNames.of(it)) }
}
