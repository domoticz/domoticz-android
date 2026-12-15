package nl.hnogames.domoticzapi.Parsers;

import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import nl.hnogames.domoticzapi.Containers.EnergyBalanceInfo;
import nl.hnogames.domoticzapi.Interfaces.EnergyBalanceReceiver;
import nl.hnogames.domoticzapi.Interfaces.JSONParserInterface;
import nl.hnogames.domoticzapi.Utils.DomoticzStatusException;

/**
 * Parser for the energy balance reply
 */
public class EnergyBalanceParser implements JSONParserInterface {

    private static final String TAG = EnergyBalanceParser.class.getSimpleName();
    private final EnergyBalanceReceiver receiver;

    public EnergyBalanceParser(EnergyBalanceReceiver receiver) {
        this.receiver = receiver;
    }

    @Override
    public void parseResult(String result) {
        try {
            JSONObject json = new JSONObject(result);
            if ("ERR".equalsIgnoreCase(json.optString("status"))) {
                Log.e(TAG, "EnergyBalanceParser status ERR");
                receiver.onError(new DomoticzStatusException("GetEnergyBalance returned status ERR"));
                return;
            }
            receiver.onReceive(EnergyBalanceInfo.parse(json));
        } catch (JSONException e) {
            Log.e(TAG, "EnergyBalanceParser JSON exception");
            e.printStackTrace();
            receiver.onError(e);
        }
    }

    @Override
    public void onError(Exception error) {
        Log.e(TAG, "EnergyBalanceParser of JSONParserInterface exception");
        if (receiver != null)
            receiver.onError(error);
    }
}
