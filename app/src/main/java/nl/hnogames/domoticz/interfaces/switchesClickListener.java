
package nl.hnogames.domoticz.interfaces;

import android.view.View;

import nl.hnogames.domoticzapi.Containers.DevicesInfo;

public interface switchesClickListener {

    void onSwitchClick(DevicesInfo device, boolean action);

    void onBlindClick(DevicesInfo device, int action);

    void onDimmerChange(DevicesInfo device, int value, boolean selector);

    void onButtonClick(DevicesInfo device, boolean action);

    void onLogButtonClick(DevicesInfo device);

    void onLikeButtonClick(DevicesInfo device, boolean checked);

    void onColorButtonClick(DevicesInfo device);

    void onTimerButtonClick(DevicesInfo device);

    void onNotificationButtonClick(DevicesInfo device);

    void onSecurityPanelButtonClick(DevicesInfo device);

    void onStateButtonClick(DevicesInfo device, int itemsRes, int[] itemIds);

    void onSelectorChange(DevicesInfo device, int l);

    void onItemClicked(View v, int position);

    void onCameraFullScreenClick(DevicesInfo device, String name);

    void OnModeChanged(DevicesInfo utility, int id, String mode);

    /**
     * The details of a device were asked for (the device detail sheet).
     */
    void onDetailsRequested(DevicesInfo device);

    /**
     * A setpoint was chosen in the detail sheet; {@code evohome} is true for an evohome zone. Does nothing by default.
     */
    default void onSetpointChange(DevicesInfo device, double value, boolean evohome) {
    }

    /**
     * An evohome zone was set back to its schedule in the detail sheet. Does nothing by default.
     */
    default void onFollowSchedule(DevicesInfo device) {
    }

    /**
     * A colour was chosen from a chip of the detail sheet: an ARGB colour, or a kelvin value (0..100) when
     * {@code kelvin} is true. Does nothing by default.
     */
    default void onColorPreset(DevicesInfo device, int value, boolean kelvin) {
    }
}