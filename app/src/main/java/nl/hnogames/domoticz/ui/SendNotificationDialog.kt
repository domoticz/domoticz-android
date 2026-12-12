package nl.hnogames.domoticz.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.containers.NotificationInfo
import nl.hnogames.domoticz.ui.dialog.DialogFactory
import nl.hnogames.domoticz.utils.DeviceUtils
import nl.hnogames.domoticzapi.Containers.NotificationTypeInfo
import java.util.Date

/** Form to compose a notification and pick the systems to send it to; stays open until subject, message and a system are given. */
class SendNotificationDialog(private val context: Context, info: List<NotificationTypeInfo>?) {
    private val systemNames = SendNotificationInput.systems((info ?: emptyList()).map { it.name })
    private var dismissListener: DismissListener? = null

    fun interface DismissListener {
        fun OnSend(message: NotificationInfo)
    }

    fun onDismissListener(listener: DismissListener?) {
        dismissListener = listener
    }

    fun show() {
        lateinit var subjectLayout: TextInputLayout
        lateinit var messageLayout: TextInputLayout
        lateinit var subject: TextInputEditText
        lateinit var message: TextInputEditText
        lateinit var systemsError: android.widget.TextView
        val boxes = mutableListOf<MaterialCheckBox>()
        DialogFactory.form(
            context, context.getString(R.string.send_notification), context.getString(R.string.send),
            context.getString(android.R.string.cancel),
            createView = { themed ->
                LayoutInflater.from(themed).inflate(R.layout.dialog_send_notification, null).also { v ->
                    subjectLayout = v.findViewById(R.id.input_subject)
                    messageLayout = v.findViewById(R.id.input_message)
                    subject = v.findViewById(R.id.notification_subject)
                    message = v.findViewById(R.id.notification_message)
                    systemsError = v.findViewById(R.id.notification_systems_error)
                    DialogFactory.clearErrorOnEdit(subjectLayout, subject)
                    DialogFactory.clearErrorOnEdit(messageLayout, message)
                    val container = v.findViewById<LinearLayout>(R.id.notification_systems)
                    for (name in systemNames) {
                        val box = MaterialCheckBox(themed)
                        box.text = name
                        box.isChecked = name == SendNotificationInput.DEFAULT_SYSTEM
                        box.setOnCheckedChangeListener { _, _ -> systemsError.visibility = View.GONE }
                        container.addView(box)
                        boxes.add(box)
                    }
                }
            },
            onSubmit = {
                val subjectText = subject.text?.toString().orEmpty()
                val messageText = message.text?.toString().orEmpty()
                val selected = boxes.filter { it.isChecked }.map { it.text.toString() }
                subjectLayout.error = if (subjectText.isBlank()) context.getString(R.string.notification_error_subject) else null
                messageLayout.error = if (messageText.isBlank()) context.getString(R.string.notification_error_message) else null
                if (selected.isEmpty()) {
                    systemsError.setText(R.string.notification_error_system)
                    systemsError.visibility = View.VISIBLE
                }
                if (subjectText.isBlank() || messageText.isBlank() || selected.isEmpty()) {
                    false
                } else {
                    val notification = NotificationInfo(-1, subjectText, messageText, 0, Date(), true, DeviceUtils.getUniqueID(context))
                    notification.setSystems(SendNotificationInput.join(selected))
                    dismissListener?.OnSend(notification)
                    true
                }
            },
        )
    }
}
