package nl.hnogames.domoticz.adapters;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.interfaces.switchesClickListener;
import nl.hnogames.domoticz.ui.device.DeviceKey;
import nl.hnogames.domoticz.ui.device.EvohomeModes;
import nl.hnogames.domoticz.ui.device.card.DeviceCardModels;
import nl.hnogames.domoticz.ui.device.card.DeviceCommand;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;

/**
 * Hands a {@link DeviceCommand} to the {@link switchesClickListener}: the one place where a command kind becomes a
 * listener call, shared by every page that shows device cards. The listener methods keep the signatures the
 * fragments always had.
 */
public class DeviceCardDispatcher {
    /** Where a command that is about to be sent is shown at once, before the answer of the server. */
    public interface OptimisticSink {
        void applyOptimistic(DeviceKey key, DeviceCommand command);
    }

    private final Context context;
    private final switchesClickListener listener;
    private final OptimisticSink sink;

    public DeviceCardDispatcher(Context context, switchesClickListener listener, OptimisticSink sink) {
        this.context = context;
        this.listener = listener;
        this.sink = sink;
    }

    public void dispatch(DevicesInfo device, DeviceCommand command) {
        if (device == null)
            return;
        switch (command.getKind()) {
            case SWITCH:
                sink.applyOptimistic(DeviceCardModels.keyOf(device), command);
                listener.onSwitchClick(device, command.getFlag());
                break;
            case BUTTON:
                listener.onButtonClick(device, command.getFlag());
                break;
            case BLIND:
                listener.onBlindClick(device, command.getArg());
                break;
            case DIMMER:
                sink.applyOptimistic(DeviceCardModels.keyOf(device), command);
                listener.onDimmerChange(device, command.getArg(), false);
                break;
            case SELECTOR:
                sink.applyOptimistic(DeviceCardModels.keyOf(device), command);
                listener.onSelectorChange(device, command.getArg());
                break;
            case COLOR:
                listener.onColorButtonClick(device);
                break;
            case SECURITY:
                listener.onSecurityPanelButtonClick(device);
                break;
            case EVOHOME_STATE:
                listener.onStateButtonClick(device, R.array.evohome_state_names, EvohomeModes.ACTIONS);
                break;
            case INFO:
                listener.onItemLongClicked(device);
                break;
            case LOG:
                listener.onLogButtonClick(device);
                break;
            case TIMERS:
                listener.onTimerButtonClick(device);
                break;
            case NOTIFICATIONS:
                listener.onNotificationButtonClick(device);
                break;
            case CAMERA:
                listener.onCameraFullScreenClick(device, "Snapshot");
                break;
            case LIKE:
                listener.onLikeButtonClick(device, command.getFlag());
                break;
            case SETPOINT:
                if (command.getFlag())
                    listener.onSetTemperatureClick(device);
                else
                    listener.onThermostatClick(device);
                break;
            case MODE:
                showModeDialog(context, device, listener);
                break;
            case MODE_SET: {
                List<String> modes = device.getModes();
                int which = command.getArg();
                if (modes != null && which >= 0 && which < modes.size())
                    listener.OnModeChanged(device, which, modes.get(which));
                break;
            }
            case DETAILS:
                listener.onDetailsRequested(device);
                break;
            case SETPOINT_SET:
                // a command made without a value must never reach the server as a setpoint
                if (Double.isNaN(command.getValue()))
                    break;
                listener.onSetpointChange(device, command.getValue(), command.getFlag());
                break;
            case FOLLOW_SCHEDULE:
                listener.onFollowSchedule(device);
                break;
            default:
                break;
        }
    }

    /**
     * Asks which mode a thermostat gets (a single choice of its modes, the current one marked) and reports the choice
     * through {@link switchesClickListener#OnModeChanged}. Nothing is shown for a device without modes.
     */
    public static void showModeDialog(Context context, final DevicesInfo device, final switchesClickListener listener) {
        final List<String> modes = device.getModes();
        if (modes == null || modes.isEmpty())
            return;
        int current = device.getModeId();
        if (current < 0 || current >= modes.size())
            current = -1;
        DialogFactory.singleChoiceImmediate(context, context.getString(R.string.set_mode),
                new ArrayList<CharSequence>(modes), current, which -> listener.OnModeChanged(device, which, modes.get(which)));
    }
}
