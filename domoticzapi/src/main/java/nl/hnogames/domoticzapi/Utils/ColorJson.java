package nl.hnogames.domoticzapi.Utils;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * Builds the color JSON used by setcolbrightnessvalue.
 */
public final class ColorJson {
    private ColorJson() {
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    /**
     * Unencoded JSON, fields in the order m,t,r,g,b,cw,ww.
     */
    public static String json(int m, int t, int r, int g, int b, int cw, int ww) {
        return "{\"m\":" + clamp(m)
                + ",\"t\":" + clamp(t)
                + ",\"r\":" + clamp(r)
                + ",\"g\":" + clamp(g)
                + ",\"b\":" + clamp(b)
                + ",\"cw\":" + clamp(cw)
                + ",\"ww\":" + clamp(ww) + "}";
    }

    /**
     * URL-encoded (UTF-8) JSON.
     */
    public static String build(int m, int t, int r, int g, int b, int cw, int ww) {
        try {
            return URLEncoder.encode(json(m, t, r, g, b, cw, ww), "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
