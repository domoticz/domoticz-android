package nl.hnogames.domoticz.ui.message

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import com.google.android.material.color.MaterialColors
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.security.AppLock
import nl.hnogames.domoticz.security.LockActivity
import nl.hnogames.domoticz.security.LockScope
import nl.hnogames.domoticz.security.NotTheApp
import java.lang.ref.WeakReference
import com.google.android.material.R as MaterialR

/**
 * Shows the messages of the app: a bar above what is open, or a toast when there is no screen. [show] may be called
 * from any thread; everything else is for the main thread.
 */
object AppMessages {
    private const val TAG = "AppMessages"

    /** A screen which goes this soon takes the message along before it was read. */
    private const val UNREAD_MS = 2_000L
    private const val ICON_GAP_DP = 12

    /** The bar of the last message; [owner] is the activity or the sheet it is on. */
    private class Shown(
        val bar: Snackbar, val message: AppMessage, val owner: Any, val duration: Int, val at: Long,
        val text: String, val carried: Boolean,
    )

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var screen = WeakReference<Activity>(null)
    private var mainScreen = WeakReference<MainActivity>(null)

    /** A screen of the app was open in this process, so the lock of the app counts for its messages. */
    @Volatile
    private var screenSeen = false

    /** A [NotTheApp] screen in front, which others can open: nothing of the app shows on it. */
    private var aside = WeakReference<Activity>(null)
    private val sheets = ArrayList<WeakReference<DialogFragment>>()
    private var shown: Shown? = null
    private val pending = PendingMessage(SystemClock::elapsedRealtime)

    /** The bar's callback of a message which waits behind a [NotTheApp] screen. */
    private var heldCallback: Pair<AppMessage, Snackbar.Callback?>? = null
    private var focusWatch: Pair<View, ViewTreeObserver.OnWindowFocusChangeListener>? = null

    /**
     * [near] is a view of the screen the message is about. [callback] hears what happens to the bar; it hears nothing
     * when no bar is shown.
     */
    @JvmStatic
    @JvmOverloads
    fun show(context: Context?, message: AppMessage, near: View? = null, callback: Snackbar.Callback? = null) {
        val app = context?.applicationContext ?: return
        // posted also from the main thread: a screen which is closed right after the call is then known to close
        main.post {
            try {
                deliver(app, message, near, callback, MessageRules.duration(message))
            } catch (e: RuntimeException) {
                Log.e(TAG, "Message failed: ${e.javaClass.simpleName}")
            }
        }
    }

    /**
     * [show] as a toast, also with a screen open: for a screen which is closing or about to, and for news which must
     * not take the place of a bar just shown.
     */
    @JvmStatic
    fun showAsToast(context: Context?, message: AppMessage) {
        val app = context?.applicationContext ?: return
        main.post {
            try {
                deliver(app, message, null, null, MessageRules.duration(message), true)
            } catch (e: RuntimeException) {
                Log.e(TAG, "Message failed: ${e.javaClass.simpleName}")
            }
        }
    }

    /**
     * For the screen after [activity], which is closing or about to be made again: shown there once it has the focus,
     * see [PendingMessage]. A toast when nothing comes after it.
     */
    @JvmStatic
    fun showNext(activity: Activity, message: AppMessage) {
        main.post {
            // asked here: finish() comes after the call
            if (activity.isFinishing && activity.isTaskRoot) {
                showAsToast(activity, message)
            } else {
                pending.put(message, activity, underLock = isLocked())
                flush()
            }
        }
    }

    /** The app lock was answered. */
    @JvmStatic
    fun unlocked() {
        main.post {
            pending.unlocked()
            flush()
        }
    }

    /** Shows what waits for the screen in front, once its window has the focus: a bar under a dialog is not seen. */
    private fun flush() {
        focusWatch?.let { (view, listener) -> view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
        focusWatch = null
        val activity = screen.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
        if (pending.isEmpty) {
            heldCallback = null
            return
        }
        if (!activity.hasWindowFocus()) {
            val view = activity.window.decorView
            val listener = ViewTreeObserver.OnWindowFocusChangeListener { focused -> if (focused) main.post { flush() } }
            view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
            focusWatch = view to listener
            return
        }
        val message = pending.take(activity, isLocked())
        val callback = heldCallback?.takeIf { it.first === message }?.second
        // taken or expired
        if (pending.isEmpty) heldCallback = null
        if (message == null) return
        try {
            deliver(activity.applicationContext, message, null, callback, MessageRules.duration(message))
        } catch (e: RuntimeException) {
            Log.e(TAG, "Message failed: ${e.javaClass.simpleName}")
        }
    }

    /**
     * A bar with a button on [view] itself, shown at once: an offer such as Undo must not move to a sheet or turn into
     * a toast, and [callback] hears what happens to it. Main thread only.
     */
    @JvmStatic
    @JvmOverloads
    fun offer(
        view: View, message: AppMessage, callback: Snackbar.Callback? = null, above: View? = null,
        duration: Int = MessageRules.duration(message),
    ) {
        val app = view.context.applicationContext
        val text = MessageText.safe(message.text, hosts(app), message.generic ?: app.getString(R.string.message_hidden))
        // nothing shows over the app lock; the callback hears nothing, so the offer is not taken as turned down
        if (text.isBlank() || isLocked()) return
        try {
            val bar = Snackbar.make(view, text, duration)
            decorate(bar, message.kind)
            if (message.hasAction) bar.setAction(message.actionLabel) { message.action?.run() }
            callback?.let { bar.addCallback(it) }
            above?.let { bar.anchorView = it }
            bar.show()
        } catch (e: RuntimeException) {
            // no bar and so no event: what was offered is not taken as turned down
            Log.e(TAG, "No bar: ${e.javaClass.simpleName}")
            toast(app, text, duration)
        }
    }

    /** [show] for a text of the app itself. */
    @JvmStatic
    @JvmOverloads
    fun show(context: Context?, @StringRes text: Int, kind: MessageKind = MessageKind.INFO, long: Boolean = false) {
        if (context != null) show(context, AppMessage(context.getString(text), kind, long, fixed = true))
    }

    fun resumed(activity: Activity) {
        // not noted as the screen: what waits stays, and the lock of the main screen still counts
        if (activity is NotTheApp) {
            aside = WeakReference(activity)
            return
        }
        aside.clear()
        pending.uncovered()
        screen = WeakReference(activity)
        if (activity is MainActivity) mainScreen = WeakReference(activity)
        if (LockScope.of(activity.javaClass) != LockScope.EXEMPT) screenSeen = true
        flush()
    }

    fun paused(activity: Activity) {
        TryAgain.leave()
        if (screen.get() === activity) screen.clear()
    }

    /** The screen is covered or closed: a message it could hardly show is told again as a toast. */
    fun stopped(activity: Activity) {
        if (aside.get() === activity) {
            aside.clear()
            // one which is being made again is still in the way
            if (!activity.isChangingConfigurations) pending.uncovered()
        }
        val last = shown ?: return
        if (last.owner !== activity) return
        shown = null
        if (!last.bar.isShownOrQueued || SystemClock.elapsedRealtime() - last.at >= UNREAD_MS) return
        // nor as a toast over a screen which others can open
        asideInFront()?.let { return hold(last.message, it) }
        toast(activity.applicationContext, last.text, last.duration)
    }

    fun sheetShown(sheet: DialogFragment) {
        sheets.removeAll { it.get() == null || it.get() === sheet }
        sheets.add(WeakReference(sheet))
    }

    fun sheetStopped(sheet: DialogFragment) {
        sheets.removeAll { it.get() == null || it.get() === sheet }
        val last = shown ?: return
        if (last.owner !== sheet) return
        shown = null
        // closed by itself, or along with its activity
        val closing = sheet.isRemoving || sheet.activity?.isFinishing == true
        if (!closing || !last.bar.isShownOrQueued) return
        // one with a callback stays as it is: a second bar would tell it twice
        if (last.carried) return
        val left = if (last.duration == MessageRules.STICKY) {
            MessageRules.STICKY
        } else {
            (last.duration - (SystemClock.elapsedRealtime() - last.at)).toInt()
        }
        if (left != MessageRules.STICKY && left <= 0) return
        val app = sheet.context?.applicationContext ?: return
        last.bar.dismiss()
        main.post {
            try {
                deliver(app, last.message, null, null, left)
            } catch (e: RuntimeException) {
                Log.e(TAG, "Message failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun deliver(
        app: Context, message: AppMessage, near: View?, callback: Snackbar.Callback?, duration: Int,
        asToast: Boolean = false,
    ) {
        // not even a toast, which would lie over it: it waits for a screen of the app
        asideInFront()?.let { return hold(message, it, callback) }
        var text = MessageText.safe(message.text, hosts(app), message.generic ?: app.getString(R.string.message_hidden))
        if (text.isBlank()) return
        val activity = screen.get()?.takeUnless { it.isFinishing || it.isDestroyed }
        val locked = isLocked()
        val sheet = activity?.let { openSheet(it) }
        val anchored = near != null && activity != null && near.isShown && near.rootView === activity.window.decorView
        val place = MessageRules.place(
            locked, activity != null, sheet != null, anchored, message.hasAction,
            activity?.hasWindowFocus() == true, message.fixed || message.generic != null,
        )
        if (place == MessageRules.Place.NOWHERE) return
        text = MessageRules.text(locked, message.fixed, text, message.generic)
        if (asToast || place == MessageRules.Place.TOAST || activity == null) return toast(app, text, duration)

        val window = activity.window.decorView
        val sheetRoot = if (place == MessageRules.Place.SHEET) sheet?.dialog?.window?.decorView else null
        val offer = hasButton(window) || sheetRoot != null && hasButton(sheetRoot)
        val owner: Any = if (sheetRoot != null) sheet!! else activity
        val last = shown?.takeIf { it.owner === owner && it.bar.isShownOrQueued }
        when (MessageRules.replace(message, last?.message, offer)) {
            MessageRules.Replace.KEEP -> return
            MessageRules.Replace.TOAST -> return toast(app, text, duration)
            MessageRules.Replace.SHOW -> Unit
        }
        val host = when {
            sheetRoot != null -> views(sheetRoot).firstOrNull { it is CoordinatorLayout }
                ?: sheetRoot.findViewById(android.R.id.content)
            anchored -> near
            else -> screenHost(window)
        } ?: return toast(app, text, duration)
        val bar = try {
            Snackbar.make(host, text, duration)
        } catch (e: RuntimeException) {
            Log.e(TAG, "No bar: ${e.javaClass.simpleName}")
            return toast(app, text, duration)
        }
        decorate(bar, message.kind)
        if (message.hasAction) bar.setAction(message.actionLabel) { message.action?.run() }
        bar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(dismissed: Snackbar?, event: Int) {
                if (shown?.bar === dismissed) shown = null
            }
        })
        callback?.let { bar.addCallback(it) }
        if (sheetRoot == null) anchor(window)?.let { bar.anchorView = it }
        bar.show()
        shown = Shown(bar, message, owner, duration, SystemClock.elapsedRealtime(), text, callback != null)
    }

    /** What may be said aloud of [text]: the same as a bar would show of it now. */
    internal fun spoken(context: Context, text: String): String {
        val app = context.applicationContext
        return MessageRules.spoken(isLocked(), text, hosts(app), app.getString(R.string.server_error_no_message))
    }

    /** Whether the app lock holds messages back now, see [MessageRules.locked]. */
    internal fun isLocked(): Boolean {
        val resumed = screen.get()
        return MessageRules.locked(
            exemptInFront = resumed != null && LockScope.of(resumed.javaClass) == LockScope.EXEMPT,
            lockInFront = resumed is LockActivity,
            screenSeen = screenSeen,
            // asked only once a screen was seen: the lock is set up then
            appLocked = screenSeen && AppLock.isLocked(),
        )
    }

    /**
     * The [NotTheApp] screen which is in front. In split screen a screen of the app can get the focus back without
     * being resumed, so that counts too.
     */
    private fun asideInFront(): Activity? = aside.get()?.takeUnless {
        screen.get()?.hasWindowFocus() == true || mainScreen.get()?.hasWindowFocus() == true
    }

    private fun hold(message: AppMessage, front: Activity, callback: Snackbar.Callback? = null) {
        heldCallback = message to callback
        pending.put(message, front, behind = true, underLock = isLocked())
        flush()
    }

    private fun toast(app: Context, text: String, duration: Int) {
        val length = if (duration == MessageRules.SHORT) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
        Toast.makeText(app, text, length).show()
    }

    private fun hosts(app: Context): List<String> = try {
        val server = StaticHelper.getServerUtil(app).activeServer
        listOfNotNull(
            MessageText.hostOf(server?.remoteServerUrl), MessageText.hostOf(server?.localServerUrl),
        )
    } catch (e: Exception) {
        Log.e(TAG, "No server: ${e.javaClass.simpleName}")
        emptyList()
    }

    /** The newest sheet which shows on [activity]. */
    private fun openSheet(activity: Activity): DialogFragment? = sheets.asReversed()
        .mapNotNull { it.get() }
        .firstOrNull { it.dialog?.isShowing == true && it.activity === activity }

    private fun views(root: View): Sequence<View> = sequence {
        val queue = ArrayDeque<View>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val view = queue.removeFirst()
            if (view.visibility != View.VISIBLE) continue
            yield(view)
            if (view is ViewGroup) for (i in 0 until view.childCount) queue.add(view.getChildAt(i))
        }
    }

    /** Whether a bar with a button shows in [root], also one which was not made here. */
    private fun hasButton(root: View): Boolean = views(root).any { it.id == MaterialR.id.snackbar_action }

    private fun isFloatingButton(view: View) = view is FloatingActionButton || view is ExtendedFloatingActionButton

    /** The layout which moves a floating button out of the way, else the outermost one, else the content. */
    private fun screenHost(window: View): View? {
        val layouts = views(window).filterIsInstance<CoordinatorLayout>().toList()
        return layouts.firstOrNull { layout ->
            (0 until layout.childCount).any { isFloatingButton(layout.getChildAt(it)) }
        } ?: layouts.firstOrNull() ?: window.findViewById(android.R.id.content)
    }

    /** What the bar has to stay above: the bottom navigation, or a floating button which does not move by itself. */
    private fun anchor(window: View): View? {
        // under the keyboard these are hidden, and a bar above them would be too
        if (ViewCompat.getRootWindowInsets(window)?.isVisible(WindowInsetsCompat.Type.ime()) == true) return null
        window.findViewById<View>(R.id.BottomNavigation)?.takeIf { it.isShown && it.height > 0 }?.let { return it }
        return views(window).firstOrNull { isFloatingButton(it) && it.parent !is CoordinatorLayout && it.height > 0 }
    }

    private fun decorate(bar: Snackbar, kind: MessageKind) {
        val view = bar.view.findViewById<TextView>(MaterialR.id.snackbar_text) ?: return
        val (icon, tint) = when (kind) {
            MessageKind.SUCCESS -> R.drawable.check_24px to MaterialR.attr.colorPrimaryInverse
            MessageKind.INFO -> R.drawable.info_24px to MaterialR.attr.colorPrimaryInverse
            MessageKind.ERROR -> R.drawable.error_outline_24px to MaterialR.attr.colorErrorContainer
            MessageKind.UNDO -> R.drawable.undo_24px to MaterialR.attr.colorPrimaryInverse
        }
        val drawable = AppCompatResources.getDrawable(view.context, icon)?.mutate() ?: return
        drawable.setTint(MaterialColors.getColor(view, tint))
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(drawable, null, null, null)
        view.compoundDrawablePadding = (ICON_GAP_DP * view.resources.displayMetrics.density).toInt()
        view.gravity = Gravity.CENTER_VERTICAL or Gravity.START
    }
}
