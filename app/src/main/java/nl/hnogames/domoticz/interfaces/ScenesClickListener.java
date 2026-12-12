
package nl.hnogames.domoticz.interfaces;

@SuppressWarnings("unused")
public interface ScenesClickListener {

    void onSceneClick(int idx, boolean action);

    void onLikeButtonClick(int idx, boolean checked);

    void onLogButtonClick(int idx);

    void onTimerButtonClick(int idx);

    /**
     * The details of a scene or group were asked for (the detail sheet).
     */
    void onDetailsRequested(int idx);
}