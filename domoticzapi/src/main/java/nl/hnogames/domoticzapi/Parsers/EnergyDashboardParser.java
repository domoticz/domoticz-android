package nl.hnogames.domoticzapi.Parsers;

import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import nl.hnogames.domoticzapi.Containers.EnergyDashboardInfo;
import nl.hnogames.domoticzapi.Interfaces.EnergyDashboardReceiver;
import nl.hnogames.domoticzapi.Interfaces.JSONParserInterface;
import nl.hnogames.domoticzapi.Utils.DomoticzStatusException;

/**
 * Parser for energy dashboard configuration data
 */
public class EnergyDashboardParser implements JSONParserInterface {

    private static final String TAG = EnergyDashboardParser.class.getSimpleName();
    private EnergyDashboardReceiver receiver;

    public EnergyDashboardParser(EnergyDashboardReceiver receiver) {
        this.receiver = receiver;
    }

    @Override
    public void parseResult(String result) {
        try {
            JSONObject json = new JSONObject(result);
            DomoticzStatusException err = DomoticzStatusException.check(json, "GetEnergyDashboardDevices");
            if (err != null) {
                Log.e(TAG, "EnergyDashboardParser status ERR");
                receiver.onError(err);
                return;
            }
            receiver.onReceiveEnergyDashboard(EnergyDashboardInfo.parse(json));
        } catch (JSONException e) {
            Log.e(TAG, "EnergyDashboardParser JSON exception");
            receiver.onError(e);
        }
    }

    @Override
    public void onError(Exception error) {
        Log.e(TAG, "EnergyDashboardParser of JSONParserInterface exception");
        if (receiver != null)
            receiver.onError(error);
    }
}
