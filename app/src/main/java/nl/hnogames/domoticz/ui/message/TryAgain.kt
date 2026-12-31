package nl.hnogames.domoticz.ui.message

import android.app.Activity
import android.content.Context
import android.graphics.Rect
import android.view.View
import androidx.annotation.StringRes
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver

/** A command which is about to be sent, and how to send it once more. No passcode is in it: see [RetryRules]. */
class Resend internal constructor(
    internal val idx: Int,
    internal val count: Long,
    internal val serverId: String?,
    internal val serverName: String?,
    internal val command: RetryCommand,
    internal val send: Runnable,
)

/** The "Try again" button of a failed command. Main thread only; kept in memory only, at most one at a time. */
object TryAgain {
    private val counts = CommandCount()

    /** The bar which shows the offer, and whether that offer was taken away. */
    private class Offer(val idx: Int) {
        var bar: Snackbar? = null
        var left = false

        /** The view the offer belongs to; gone from the window, the screen is left. */
        var anchor: View? = null
        var detached: View.OnAttachStateChangeListener? = null
    }

    private var current: Offer? = null

    /** To be called for every command to a device, right before it is sent. */
    @JvmStatic
    fun sending(context: Context, device: DevicesInfo, command: RetryCommand, send: Runnable): Resend {
        val server = server(context)
        // a newer command for the device: its offer goes at once, not only when tapped
        if (current?.idx == device.idx) leave()
        return Resend(device.idx, counts.next(device.idx), server?.first, server?.second, command, send)
    }

    /** The screen of the offer is left. */
    @JvmStatic
    fun leave() {
        val offer = current ?: return
        current = null
        offer.left = true
        offer.detached?.let { offer.anchor?.removeOnAttachStateChangeListener(it) }
        offer.bar?.dismiss()
    }

    /**
     * [CommandFailures.tell], with the button where [RetryRules] allows one. [device] is the one of the list, with any
     * state which was shown ahead already put back.
     */
    @JvmStatic
    fun tell(
        host: Activity?, context: Context, anchor: View?, failure: CommandFailure, @StringRes refused: Int,
        device: DevicesInfo, resend: Resend,
    ) {
        val before = RetryDevice.of(device)
        // nor is it made for a command which a newer one already followed
        if (anchor == null || !counts.newest(resend.idx, resend.count) ||
            !RetryRules.offered(resend.command, failure.kind, before)
        ) {
            CommandFailures.tell(host, context, anchor, failure, refused)
            return
        }
        offer(host, context, anchor, failure, before, resend)
    }

    private fun offer(
        host: Activity?, context: Context, anchor: View, failure: CommandFailure, before: RetryDevice, resend: Resend,
    ) {
        leave()
        val offer = Offer(resend.idx)
        current = offer
        val detached = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {}

            override fun onViewDetachedFromWindow(view: View) = leave()
        }
        offer.anchor = anchor
        offer.detached = detached
        anchor.addOnAttachStateChangeListener(detached)
        val retry = Retry(
            before,
            standing = {
                when {
                    offer.left || AppMessages.isLocked() || !onScreen(anchor) || host?.isFinishing == true ||
                        resend.serverId == null || server(context) != resend.serverId to resend.serverName -> RetryStanding.GONE
                    !counts.newest(resend.idx, resend.count) -> RetryStanding.OVERTAKEN
                    else -> RetryStanding.OPEN
                }
            },
            read = { found, failed -> read(context, resend.idx, found, failed) },
            send = { resend.send.run() },
            changed = {
                AppMessages.show(context, AppMessage(context.getString(R.string.command_device_changed), MessageKind.ERROR, true, fixed = true), anchor)
            },
            unread = {
                // still not reachable: told, and offered again for the user to decide
                offer(host, context, anchor, failure, before, resend)
            },
        )
        CommandFailures.tell(
            host, context, anchor, failure, 0,
            context.getString(R.string.command_try_again), { retry.tap() },
            object : Snackbar.Callback() {
                override fun onShown(bar: Snackbar) {
                    if (offer.left) bar.dismiss() else offer.bar = bar
                }
            },
        )
    }

    private fun read(context: Context, idx: Int, found: (RetryDevice?) -> Unit, failed: () -> Unit) {
        StaticHelper.getDomoticz(context).getDeviceFresh(object : DevicesReceiver {
            override fun onReceiveDevices(devices: ArrayList<DevicesInfo>?) {}

            override fun onReceiveDevice(device: DevicesInfo?) = found(device?.let { RetryDevice.of(it) })

            override fun onError(error: Exception?) = failed()
        }, idx, false)
    }

    /** A page of a pager beside the one in view stays attached and is not in view. */
    private fun onScreen(view: View): Boolean =
        view.isAttachedToWindow && view.isShown && view.getGlobalVisibleRect(Rect())

    private fun server(context: Context): Pair<String, String?>? = runCatching {
        val server = StaticHelper.getServerUtil(context).activeServer
        server.serverUniqueId.orEmpty() to server.serverName
    }.getOrNull()
}
