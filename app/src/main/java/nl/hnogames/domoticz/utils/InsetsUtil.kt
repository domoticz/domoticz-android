package nl.hnogames.domoticz.utils

import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.AbsListView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import nl.hnogames.domoticz.R

/**
 * Per-view window inset helpers for edge-to-edge screens. Each helper records the padding/margin the
 * view had in its layout and adds the inset on top of it, so calling it twice or re-dispatching insets
 * never accumulates. The helpers install an OnApplyWindowInsetsListener on the given view and return
 * the insets unchanged (never consumed), so siblings and children still receive them.
 *
 * Do not call them on an AppBarLayout (use [applyTopToAppBar]) or on views whose own insets handling
 * must stay intact (CoordinatorLayout with fitsSystemWindows, DrawerLayout, CollapsingToolbarLayout).
 *
 * The "horizontal" insets are systemBars + displayCutout left/right, so they cover a landscape
 * cutout and a 3-button navigation bar on the side.
 */
object InsetsUtil {
    private val BARS_AND_CUTOUT =
        WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
    private val BARS_AND_IME =
        WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
            WindowInsetsCompat.Type.ime()

    private class Initial(val l: Int, val t: Int, val r: Int, val b: Int, val minHeight: Int, val height: Int)

    private fun initialOf(view: View): Initial {
        (view.getTag(R.id.tag_insets_initial) as? Initial)?.let { return it }
        val lp = view.layoutParams
        val initial = Initial(
            view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom,
            view.minimumHeight, lp?.height ?: 0
        )
        view.setTag(R.id.tag_insets_initial, initial)
        return initial
    }

    private fun install(view: View, listener: (View, WindowInsetsCompat, Initial) -> Unit) {
        val firstTime = view.getTag(R.id.tag_insets_initial) == null
        val initial = initialOf(view)
        if (firstTime) {
            // views added after the first dispatch (fragments) must get the current insets when attached
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = ViewCompat.requestApplyInsets(v)
                override fun onViewDetachedFromWindow(v: View) {}
            })
        }
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            listener(v, insets, initial)
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }

    private fun setClipToPaddingFalse(view: View) {
        when (view) {
            is ViewGroup -> view.clipToPadding = false
        }
    }

    /**
     * The AppBarLayout draws under the status bar and applies the top inset itself when
     * fitsSystemWindows is set; this only makes sure the flag is on and leaves its listener alone.
     */
    @JvmStatic
    fun applyTopToAppBar(appBar: AppBarLayout) {
        appBar.fitsSystemWindows = true
    }

    /**
     * Top inset for a toolbar that is not inside an AppBarLayout: grows its fixed height by the
     * status bar / cutout height and pads its content down, the background stays edge to edge.
     */
    @JvmStatic
    fun applyTopToStandaloneToolbar(toolbar: View) {
        install(toolbar) { v, insets, initial ->
            val top = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()).top
            v.setPadding(v.paddingLeft, initial.t + top, v.paddingRight, v.paddingBottom)
            // wrap_content / match_parent (<= 0): keep the layout height; the top padding makes the view
            // taller, and minHeight (which includes padding) grows by the inset so the content is not squashed
            if (initial.minHeight > 0) v.minimumHeight = initial.minHeight + top
            val lp = v.layoutParams
            if (lp != null && initial.height > 0) {
                lp.height = initial.height + top
                v.layoutParams = lp
            }
        }
    }

    /** Left/right padding for system bars and display cutout (landscape), content keeps its own padding. */
    @JvmStatic
    fun padHorizontalCutout(view: View) {
        install(view) { v, insets, initial ->
            val i = insets.getInsets(BARS_AND_CUTOUT)
            v.setPadding(initial.l + i.left, v.paddingTop, initial.r + i.right, v.paddingBottom)
        }
    }

    /**
     * Bottom padding for a list/scroll view so the last item can scroll above the navigation bar
     * and the keyboard. clipToPadding is turned off so content scrolls behind the transparent bars.
     * [withHorizontal] also adds the left/right cutout/side-bar insets.
     */
    @JvmStatic
    @JvmOverloads
    fun padBottomForScrollingContent(view: View, withHorizontal: Boolean = false) {
        setClipToPaddingFalse(view)
        if (view is AbsListView) view.clipToPadding = false
        if (view is RecyclerView) view.clipToPadding = false
        install(view) { v, insets, initial ->
            val i = insets.getInsets(BARS_AND_IME)
            val l = if (withHorizontal) initial.l + i.left else v.paddingLeft
            val r = if (withHorizontal) initial.r + i.right else v.paddingRight
            v.setPadding(l, v.paddingTop, r, initial.b + i.bottom)
        }
    }

    /** State of a content host (R.id.main): which hosted list, if any, currently owns the bottom inset. */
    private class HostState {
        var owner: java.lang.ref.WeakReference<View>? = null
    }

    private fun activityOf(context: android.content.Context): android.app.Activity? {
        var c: android.content.Context? = context
        while (c is android.content.ContextWrapper) {
            if (c is android.app.Activity) return c
            c = c.baseContext
        }
        return null
    }

    /** Nearest ancestor with id R.id.main, or null. */
    private fun hostOf(view: View): View? {
        var p = view.parent
        while (p is View) {
            if (p.id == R.id.main) return p
            p = p.parent
        }
        return null
    }

    /**
     * Content host (R.id.main of a toolbar screen whose fragments are not hosted by MainActivity). The host
     * always gets the left/right insets and, unless a hosted list owns the bottom (see
     * [padBottomForHostedList]), the bottom bars + keyboard inset too (charts, camera, forms).
     * Installed once per host view.
     */
    @JvmStatic
    fun padHostedContent(host: ViewGroup) {
        if (host.getTag(R.id.tag_hosted_list) != null) return
        val state = HostState()
        host.setTag(R.id.tag_hosted_list, state)
        setClipToPaddingFalse(host)
        install(host) { v, insets, initial ->
            val i = insets.getInsets(BARS_AND_IME)
            val bottom = if (state.owner?.get() != null) 0 else i.bottom
            v.setPadding(initial.l + i.left, v.paddingTop, initial.r + i.right, initial.b + bottom)
        }
    }

    /**
     * A hosted fragment's main scrolling view (RecyclerView, ListView, ScrollView) opts in here to take
     * over the bottom inset: bars + keyboard as bottom padding with clipToPadding=false, so rows scroll
     * behind the transparent navigation bar. While the list is attached it is registered as the owner
     * on its host (nearest ancestor with id R.id.main), which then does not pad the bottom itself; when
     * the list detaches it releases ownership, only if it is still the registered owner (a replacing
     * fragment may already have taken over), and the host re-applies its insets.
     *
     * In MainActivity the host never pads the bottom; the list is padded except while a fragment owns a
     * bottom bar (which applies the inset itself). Hosts that did not install [padHostedContent] and are
     * not MainActivity already pad their own bottom, so nothing is added.
     *
     * With several lists attached in a non-Main host, the last attached list wins the ownership.
     */
    @JvmStatic
    fun padBottomForHostedList(list: View?) {
        if (list == null) return
        setClipToPaddingFalse(list)
        install(list) { v, insets, initial ->
            val bottom = if (isOwner(v)) {
                val a = activityOf(v.context)
                if (a is nl.hnogames.domoticz.MainActivity && a.hasBottomBarOwner()) 0
                else insets.getInsets(BARS_AND_IME).bottom
            } else 0
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, initial.b + bottom)
        }
        if (list.getTag(R.id.tag_hosted_list) != null) return
        val listener = object : View.OnAttachStateChangeListener {
            var host: java.lang.ref.WeakReference<View>? = null
            override fun onViewAttachedToWindow(v: View) {
                val h = hostOf(v) ?: activityOf(v.context)?.findViewById<View>(R.id.main)
                host = h?.let { java.lang.ref.WeakReference(it) }
                (h?.getTag(R.id.tag_hosted_list) as? HostState)?.owner = java.lang.ref.WeakReference(v)
                ViewCompat.requestApplyInsets(v)
                h?.let { ViewCompat.requestApplyInsets(it) }
            }

            override fun onViewDetachedFromWindow(v: View) {
                val h = host?.get()
                host = null
                val state = h?.getTag(R.id.tag_hosted_list) as? HostState
                if (state != null && state.owner?.get() === v) state.owner = null
                h?.let { ViewCompat.requestApplyInsets(it) }
            }
        }
        list.setTag(R.id.tag_hosted_list, listener)
        list.addOnAttachStateChangeListener(listener)
        if (list.isAttachedToWindow) listener.onViewAttachedToWindow(list)
    }

    private fun isOwner(list: View): Boolean {
        val host = hostOf(list) ?: return false
        val state = host.getTag(R.id.tag_hosted_list) as? HostState
        if (state != null) return state.owner?.get() === list
        // MainActivity's own host listener never pads the bottom
        return activityOf(list.context) is nl.hnogames.domoticz.MainActivity
    }

    /** Scrolling content that also needs the landscape left/right insets. */
    @JvmStatic
    fun padScrollingContent(view: View) = padBottomForScrollingContent(view, true)

    /** Plain (non scrolling) container: horizontal insets plus bottom for the navigation bar. */
    @JvmStatic
    fun padContainer(view: View) {
        install(view) { v, insets, initial ->
            val i = insets.getInsets(BARS_AND_CUTOUT)
            v.setPadding(initial.l + i.left, v.paddingTop, initial.r + i.right, initial.b + i.bottom)
        }
    }

    /**
     * Form / dialog content: padded for the horizontal and bottom insets and for the keyboard, so the
     * focused field stays above the IME. Pass a scrolling container (ScrollView) where possible so the
     * focused field can scroll into view. Needs android:windowSoftInputMode="adjustResize" on the
     * activity for API < 30.
     */
    @JvmStatic
    fun padFormForIme(view: View) {
        install(view) { v, insets, initial ->
            val i = insets.getInsets(BARS_AND_IME)
            v.setPadding(initial.l + i.left, v.paddingTop, initial.r + i.right, initial.b + i.bottom)
        }
    }

    /**
     * Full screen form without an app bar (onboarding, widget configuration): pads all four sides for
     * the system bars, the cutout and the keyboard, so fields stay visible above the IME. Call it on
     * the view that owns the background (the padding keeps the background behind the bars).
     */
    @JvmStatic
    fun padFullScreenForm(view: View) {
        install(view) { v, insets, initial ->
            val i = insets.getInsets(BARS_AND_IME)
            v.setPadding(initial.l + i.left, initial.t + i.top, initial.r + i.right, initial.b + i.bottom)
        }
    }

    /**
     * Dialog windows are not edge to edge; this makes a dialog with text fields shrink above the
     * keyboard (keeping the requested state flags) instead of being covered by it.
     */
    @JvmField
    val IME_RESIZE_ON_SHOW = android.content.DialogInterface.OnShowListener { d ->
        (d as? android.app.Dialog)?.window?.let { w ->
            w.setSoftInputMode(
                (w.attributes.softInputMode and android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE) or
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
        }
    }

    /**
     * Lifts a FAB (or any bottom anchored view) above the navigation bar and away from a side cutout.
     * [withBottom] = false for a FAB anchored to an app bar, which only needs the side inset.
     */
    @JvmStatic
    @JvmOverloads
    fun marginBottomForFab(fab: View, withBottom: Boolean = true) {
        val lp = fab.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val base = (fab.getTag(R.id.tag_fab_initial_margins) as? IntArray)
            ?: intArrayOf(lp.bottomMargin, lp.rightMargin).also { fab.setTag(R.id.tag_fab_initial_margins, it) }
        val baseBottom = base[0]
        val baseRight = base[1]
        ViewCompat.setOnApplyWindowInsetsListener(fab) { v, insets ->
            val i = insets.getInsets(BARS_AND_CUTOUT)
            val p = v.layoutParams as ViewGroup.MarginLayoutParams
            p.bottomMargin = baseBottom + if (withBottom) i.bottom else 0
            p.rightMargin = baseRight + i.right
            v.layoutParams = p
            insets
        }
        ViewCompat.requestApplyInsets(fab)
    }

    /**
     * Bottom bar that extends under the navigation bar: its bottom padding and minimum height grow
     * by the inset once, so the menu items keep their size instead of being squashed. Left/right
     * insets are left to the parent (the content area already pads for those).
     */
    @JvmStatic
    fun padBottomForBottomBar(bar: View) {
        install(bar) { v, insets, initial ->
            val i = insets.getInsets(BARS_AND_CUTOUT)
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, initial.b + i.bottom)
            v.minimumHeight = initial.minHeight + i.bottom
        }
    }

    /** Reads the current systemBars+cutout insets of a laid out view, or NONE. */
    @JvmStatic
    fun currentBars(view: View): Insets =
        ViewCompat.getRootWindowInsets(view)?.getInsets(BARS_AND_CUTOUT) ?: Insets.NONE

    // ---- fullscreen -------------------------------------------------------------------------

    /** Hide status and navigation bars; they reappear transiently on a swipe from the edge. */
    @JvmStatic
    fun hideSystemBars(window: Window, anchor: View) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, anchor).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    @JvmStatic
    fun showSystemBars(window: Window, anchor: View) {
        WindowInsetsControllerCompat(window, anchor).show(WindowInsetsCompat.Type.systemBars())
    }

    /** Phones in landscape: the bars cost too much of the short side for graphs, floorplans and cameras. */
    @JvmStatic
    fun isPhoneLandscape(context: android.content.Context): Boolean {
        val c = context.resources.configuration
        return c.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && c.smallestScreenWidthDp < 600
    }

    /** Immersive on a phone in landscape (bars come back with a swipe from the edge), normal otherwise. */
    @JvmStatic
    fun immersiveInPhoneLandscape(window: Window, anchor: View) {
        setSystemBarsHidden(window, anchor, isPhoneLandscape(anchor.context))
    }

    @JvmStatic
    fun setSystemBarsHidden(window: Window, anchor: View, hidden: Boolean) {
        if (hidden) hideSystemBars(window, anchor) else showSystemBars(window, anchor)
    }
}
