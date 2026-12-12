package nl.hnogames.domoticz.ui

import android.content.Context
import android.view.LayoutInflater
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.ui.dialog.DialogFactory

/** Form to enter a beacon's UUID, major and minor; stays open until the input is valid. */
class AddBeaconDialog(private val context: Context, private val listener: OnDoneListener?) {

    fun interface OnDoneListener {
        fun onAdded(beacon: BeaconInfo)
    }

    fun show() {
        lateinit var uuidLayout: TextInputLayout
        lateinit var majorLayout: TextInputLayout
        lateinit var minorLayout: TextInputLayout
        lateinit var uuid: TextInputEditText
        lateinit var major: TextInputEditText
        lateinit var minor: TextInputEditText
        DialogFactory.form(
            context, context.getString(R.string.beacon), context.getString(android.R.string.ok),
            context.getString(android.R.string.cancel),
            createView = { themed ->
                LayoutInflater.from(themed).inflate(R.layout.dialog_beacon, null).also { v ->
                    uuidLayout = v.findViewById(R.id.input_uuid)
                    majorLayout = v.findViewById(R.id.input_major)
                    minorLayout = v.findViewById(R.id.input_minor)
                    uuid = v.findViewById(R.id.uuid)
                    major = v.findViewById(R.id.major)
                    minor = v.findViewById(R.id.minor)
                    DialogFactory.clearErrorOnEdit(uuidLayout, uuid)
                    DialogFactory.clearErrorOnEdit(majorLayout, major)
                    DialogFactory.clearErrorOnEdit(minorLayout, minor)
                }
            },
            onSubmit = {
                val id = uuid.text?.toString()?.trim().orEmpty()
                val majorValue = BeaconInput.parseNumber(major.text)
                val minorValue = BeaconInput.parseNumber(minor.text)
                uuidLayout.error = if (BeaconInput.isUuidValid(id)) null else context.getString(R.string.beacon_error_uuid)
                majorLayout.error = if (majorValue != null) null else context.getString(R.string.beacon_error_number)
                minorLayout.error = if (minorValue != null) null else context.getString(R.string.beacon_error_number)
                if (majorValue == null || minorValue == null || !BeaconInput.isUuidValid(id)) {
                    false
                } else {
                    val beacon = BeaconInfo()
                    beacon.id = id
                    beacon.major = majorValue
                    beacon.minor = minorValue
                    listener?.onAdded(beacon)
                    true
                }
            },
        )
    }
}
