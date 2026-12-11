package nl.hnogames.domoticz.ui.device.card

import android.content.Context
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * A grid whose column count follows its own width (see [GridSpec]; the 16dp of margins are the 8dp padding of the
 * list), so rotation, split screen and tablets just work.
 */
class AdaptiveGridLayoutManager(private val context: Context) : GridLayoutManager(context, 2) {
    override fun onLayoutChildren(recycler: RecyclerView.Recycler?, state: RecyclerView.State?) {
        if (width > 0) {
            val density = context.resources.displayMetrics.density
            val wanted = GridSpec.spanCount((width / density).toInt())
            if (wanted != spanCount) spanCount = wanted
        }
        super.onLayoutChildren(recycler, state)
    }
}
