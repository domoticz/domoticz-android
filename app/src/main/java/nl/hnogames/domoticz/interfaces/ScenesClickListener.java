
package nl.hnogames.domoticz.interfaces;

@SuppressWarnings("unused")
public interface ScenesClickListener {

    void onSceneClick(int idx, boolean action);

    void onLikeButtonClick(int idx, boolean checked);

    void onLogButtonClick(int idx);

    boolean onItemLongClicked(int position);

    void onTimerButtonClick(int idx);
}