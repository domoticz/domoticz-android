package nl.hnogames.domoticz.ui.signin

import android.app.Notification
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
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.security.AppLock
import nl.hnogames.domoticz.sensors.SensorSignIn
import nl.hnogames.domoticz.ui.servers.ServerEditorActivity
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil
import nl.hnogames.domoticzapi.Utils.SessionUtil
import nl.hnogames.domoticzapi.Utils.TwoFactor
import java.lang.ref.WeakReference

/** Asks for the two-factor code on the main screen, and tells it with a notification when that is not in front. */
object SignIn {
    private const val CHANNEL = "sign_in"
    private const val EXTRA_SERVER = "signInServer"
    private const val EXTRA_PASSWORD = "passwordServer"
    private const val UNREADABLE_TAG = "login_unreadable"

    /** After this the keys are asked again, see LoginVault. */
    private const val RECHECK_MILLIS = 31_000L

    private val desk = SignInDesk()
    private val main = Handler(Looper.getMainLooper())
    private var screen = WeakReference<FragmentActivity>(null)
    private var wanted: String? = null
    private var wantedPassword: String? = null
    private var recheck = false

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

            override fun onLoginUnreadable() {
                main.post { checkLogins(app) }
            }
        }
    }

    /** Behind the app lock nothing is asked. With the app out of sight the notification tells it, locked or not. */
    private fun locked(context: Context) = AppController.isAppInForeground() && AppLock.isLocked(context)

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
        when (desk.needed(name, background, activity != null, claim, locked(app))) {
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
        if (AppLock.isLocked(activity)) return
        val app = activity.applicationContext
        val password = wantedPassword
        wantedPassword = null
        if (password != null) main.post { enterPassword(activity, password) }
        main.post { checkLogins(app) }
        val name = wanted ?: ServerUtil(app).activeServer?.serverName ?: return
        wanted = null
        if (SessionUtil(app).getSecondFactor(name) == TwoFactor.State.NEEDED) main.post { handle(app, name, false) }
    }

    @JvmStatic
    fun paused(activity: FragmentActivity) {
        if (screen.get() === activity) screen.clear()
    }

    /** The app was opened from the notification. */
    @JvmStatic
    fun opened(intent: Intent?) {
        intent?.getStringExtra(EXTRA_PASSWORD)?.let {
            intent.removeExtra(EXTRA_PASSWORD)
            wantedPassword = it
        }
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

    /** Opens the editor of a server whose saved password cannot be read. */
    fun enterPassword(context: Context, name: String) {
        val server = server(context, name)?.takeIf { it.hasUnreadableLogin() } ?: return
        // only now: any app can open the main screen with a name of its own, which must not silence the notice
        desk.enteringPassword()
        context.startActivity(ServerEditorActivity.intent(context, server))
    }

    /** Tells of a saved password which stays unreadable; a passing failure is looked at again and not told. */
    private fun checkLogins(app: Context, again: Boolean = false) {
        val servers = ServerUtil(app)
        val broken = (listOfNotNull(servers.activeServer) + servers.serverList.orEmpty())
            .filter { it.isEnabled && it.hasUnreadableLogin() }
        if (broken.isEmpty()) {
            NotificationManagerCompat.from(app).cancel(UNREADABLE_TAG, 0)
            return
        }
        val server = broken.firstOrNull { it.hasLastingUnreadableLogin() }
        if (server == null) {
            if (!again && !recheck) {
                recheck = true
                main.postDelayed({
                    recheck = false
                    checkLogins(app, true)
                }, RECHECK_MILLIS)
            }
            return
        }
        val activity = screen.get()
        val fragments = activity?.supportFragmentManager
        // shown, or restored after a process death
        if (fragments?.findFragmentByTag(LoginNoticeDialogFragment.TAG) != null) return
        if (fragments?.isStateSaved == true) return
        val locked = activity != null && AppLock.isLocked(activity)
        when (desk.unreadable(activity != null, AppController.isAppInForeground(), locked)) {
            SignInAction.PROMPT ->
                LoginNoticeDialogFragment.of(server.serverName).showNow(fragments ?: return, LoginNoticeDialogFragment.TAG)
            SignInAction.NOTIFY -> notifyUnreadable(app, server.serverName)
            SignInAction.NOTHING -> Unit
        }
    }

    private fun cancelNotice(context: Context, name: String) =
        NotificationManagerCompat.from(context).cancel(CHANNEL, name.hashCode())

    private fun notify(app: Context, name: String) = post(
        app, CHANNEL, name.hashCode(),
        builder(app, app.getString(R.string.sign_in_notification, name), EXTRA_SERVER, name, name.hashCode()).build(),
    )

    private fun notifyUnreadable(app: Context, name: String) {
        val text = app.getString(R.string.sign_in_password_unreadable, name)
        // the lock screen gets the title alone, without the server
        val public = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.domoticz_white)
            .setContentTitle(app.getString(nl.hnogames.domoticzapi.R.string.sign_in_needed))
            .build()
        val notification = builder(app, text, EXTRA_PASSWORD, name, UNREADABLE_TAG.hashCode())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .build()
        post(app, UNREADABLE_TAG, 0, notification)
    }

    private fun builder(app: Context, text: String, extra: String, name: String, request: Int): NotificationCompat.Builder {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManagerCompat.from(app).createNotificationChannel(
                NotificationChannel(CHANNEL, app.getString(R.string.sign_in_code_title), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val open = Intent(app, MainActivity::class.java)
            .putExtra(extra, name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.domoticz_white)
            .setContentTitle(app.getString(nl.hnogames.domoticzapi.R.string.sign_in_needed))
            .setContentText(text)
            .setContentIntent(
                PendingIntent.getActivity(
                    app, request, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .setAutoCancel(true)
    }

    private fun post(app: Context, tag: String, id: Int, notification: Notification) {
        try {
            NotificationManagerCompat.from(app).notify(tag, id, notification)
        } catch (ignored: SecurityException) {
            // notifications are not allowed: the prompt comes when the app is opened
        }
    }
}
