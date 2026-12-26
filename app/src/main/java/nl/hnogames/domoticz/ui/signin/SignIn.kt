package nl.hnogames.domoticz.ui.signin

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.fragment.app.FragmentActivity
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.SensorSignIn
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil
import nl.hnogames.domoticzapi.Utils.SessionUtil
import nl.hnogames.domoticzapi.Utils.TwoFactor
import java.lang.ref.WeakReference

/** Asks for the two-factor code on the main screen, and tells it with a notification when that is not in front. */
object SignIn {
    private const val CHANNEL = "sign_in"
    private const val EXTRA_SERVER = "signInServer"

    private val desk = SignInDesk()
    private val main = Handler(Looper.getMainLooper())
    private var screen = WeakReference<FragmentActivity>(null)
    private var wanted: String? = null

    @JvmStatic
    fun init(context: Context) {
        val app = context.applicationContext
        TwoFactor.listener = object : TwoFactor.Listener {
            override fun onSignInNeeded(serverName: String, background: Boolean) {
                main.post { handle(app, serverName, background) }
            }

            override fun onSettled(serverName: String) {
                main.post { settled(app, serverName) }
            }
        }
    }

    private fun locked(activity: FragmentActivity?) = (activity as? MainActivity)?.isAppLocked == true

    private fun server(context: Context, name: String): ServerInfo? {
        val servers = ServerUtil(context)
        return (servers.serverList.orEmpty() + listOfNotNull(servers.activeServer)).firstOrNull { it.serverName == name }
    }

    private fun handle(app: Context, name: String, background: Boolean) {
        // a connection test has a server of its own, which is not stored
        if (server(app, name) == null) return
        val activity = screen.get()
        if (activity != null) {
            val showing = activity.supportFragmentManager.findFragmentByTag(SignInDialogFragment.TAG) != null
            // a prompt restored after a process death is unknown to the desk
            if (showing && !background) return
            if (!showing) desk.dropped()
        }
        val session = SessionUtil(app)
        val claim = { session.claimSignInNotice(name) }
        when (desk.needed(name, background, activity != null, claim, locked(activity))) {
            SignInAction.PROMPT -> show(activity ?: return, name)
            SignInAction.NOTIFY -> notify(app, name)
            SignInAction.NOTHING -> Unit
        }
    }

    private fun show(activity: FragmentActivity, name: String) {
        val fragments = activity.supportFragmentManager
        if (fragments.isStateSaved) return desk.dropped()
        // at once, so that a request which fails right after finds it
        SignInDialogFragment.of(name).showNow(fragments, SignInDialogFragment.TAG)
    }

    @JvmStatic
    fun resumed(activity: FragmentActivity) {
        screen = WeakReference(activity)
        // what the notification asked for is kept until the unlock
        if (locked(activity)) return lock(activity)
        val app = activity.applicationContext
        val name = wanted ?: ServerUtil(app).activeServer?.serverName ?: return
        wanted = null
        if (SessionUtil(app).getSecondFactor(name) == TwoFactor.State.NEEDED) main.post { handle(app, name, false) }
    }

    /** The app lock is pending: a code dialog must not stay over it. It is offered again after the unlock. */
    @JvmStatic
    fun lock(activity: FragmentActivity) {
        val dialog = activity.supportFragmentManager.findFragmentByTag(SignInDialogFragment.TAG)
            as? SignInDialogFragment ?: return
        wanted = dialog.server
        desk.dropped()
        dialog.dismissAllowingStateLoss()
    }

    @JvmStatic
    fun paused(activity: FragmentActivity) {
        if (screen.get() === activity) screen.clear()
    }

    /** The app was opened from the notification. */
    @JvmStatic
    fun opened(intent: Intent?) {
        val name = intent?.getStringExtra(EXTRA_SERVER) ?: return
        intent.removeExtra(EXTRA_SERVER)
        wanted = name
        desk.asked()
    }

    @JvmStatic
    fun retry() = desk.asked()

    fun cancelled(name: String) = desk.cancelled(name)

    fun signedIn(context: Context, name: String) {
        desk.signedIn(name)
        cancelNotice(context, name)
        SensorSignIn.changed(context, name, false)
    }

    private fun settled(context: Context, name: String) {
        desk.settled(name)
        cancelNotice(context, name)
        SensorSignIn.changed(context, name, false)
    }

    private fun cancelNotice(context: Context, name: String) =
        NotificationManagerCompat.from(context).cancel(CHANNEL, name.hashCode())

    private fun notify(app: Context, name: String) {
        val manager = NotificationManagerCompat.from(app)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, app.getString(R.string.sign_in_code_title), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val open = Intent(app, MainActivity::class.java)
            .putExtra(EXTRA_SERVER, name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val notification = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.domoticz_white)
            .setContentTitle(app.getString(nl.hnogames.domoticzapi.R.string.sign_in_needed))
            .setContentText(app.getString(R.string.sign_in_notification, name))
            .setContentIntent(
                PendingIntent.getActivity(
                    app, name.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(CHANNEL, name.hashCode(), notification)
        } catch (ignored: SecurityException) {
            // notifications are not allowed: the prompt comes when the app is opened
        }
    }
}
