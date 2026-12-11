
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

    void onThermostatClick(DevicesInfo device);

    void onSetTemperatureClick(DevicesInfo device);

    void onSecurityPanelButtonClick(DevicesInfo device);

    void onStateButtonClick(DevicesInfo device, int itemsRes, int[] itemIds);

    void onSelectorChange(DevicesInfo device, int l);

    void onItemClicked(View v, int position);

    boolean onItemLongClicked(DevicesInfo device);

    void onCameraFullScreenClick(DevicesInfo device, String name);

    void OnModeChanged(DevicesInfo utility, int id, String mode);

    /**
     * The details of a device were asked for (the device detail sheet). A page without a sheet shows the info dialog.
     */
    default void onDetailsRequested(DevicesInfo device) {
        onItemLongClicked(device);
    }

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
}