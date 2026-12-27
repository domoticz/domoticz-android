package nl.hnogames.domoticzapi.Parsers;

import com.android.volley.ParseError;

import org.json.JSONException;
import org.json.JSONObject;

import nl.hnogames.domoticzapi.Interfaces.JSONParserInterface;
import nl.hnogames.domoticzapi.Interfaces.ServerLocationReceiver;

/**
 * The "Latitude" and "Longitude" of getforecastconfig. The status is not looked at: the server says "Error" also when
 * it has them, such as with a forecast hardware without a page.
 */
public class ForecastLocationParser implements JSONParserInterface {
    private final ServerLocationReceiver receiver;

    public ForecastLocationParser(ServerLocationReceiver receiver) {
        this.receiver = receiver;
    }

    @Override
    public void parseResult(String result) {
        JSONObject json;
        try {
            json = new JSONObject(result);
        } catch (JSONException e) {
            receiver.onError(unreadable());
            return;
        }
        receiver.onReceiveLocation(number(json, "Latitude"), number(json, "Longitude"));
    }

    @Override
    public void onError(Exception error) {
        // the message of a reply which could not be read quotes it, location and all
        receiver.onError(error instanceof ParseError || error instanceof JSONException ? unreadable() : error);
    }

    private static JSONException unreadable() {
        return new JSONException("getforecastconfig reply could not be read");
    }

    private static double number(JSONObject json, String name) {
        try {
            return Double.parseDouble(json.optString(name));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }
}
