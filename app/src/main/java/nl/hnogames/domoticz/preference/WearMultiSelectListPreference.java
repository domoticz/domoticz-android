package nl.hnogames.domoticz.preference;

import android.content.Context;
import android.util.AttributeSet;

import androidx.preference.MultiSelectListPreference;

/**
 * The Wear items setting: a set of device idx strings, read by WearMessageListenerService (an empty set means the favourites). Storage and
 * default are those of MultiSelectListPreference; the stock dialog is replaced by the device picker, which loads the devices itself when it
 * opens (see PreferenceDialogRouter).
 */
public class WearMultiSelectListPreference extends MultiSelectListPreference {
    public WearMultiSelectListPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }
}
