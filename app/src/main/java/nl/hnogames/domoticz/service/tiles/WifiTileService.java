package nl.hnogames.domoticz.service.tiles;

import nl.hnogames.domoticz.billing.EntitlementRepository;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.TilePermissions;
import nl.hnogames.domoticz.triggers.TriggerFeatureSwitch;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;

public class WifiTileService extends TileService {
    private SharedPrefUtil mSharedPrefUtil;

    @Override
    public void onClick() {
        super.onClick();

        if (mSharedPrefUtil == null)
            mSharedPrefUtil = new SharedPrefUtil(this);

        boolean isEnabled = !mSharedPrefUtil.isWifiEnabled();
        if (isEnabled) {
            if (!EntitlementRepository.isPremium()) {
                UsefulBits.showPremiumToast(this, getString(R.string.beacon));
                return;
            }
        }

        if (isEnabled && !TilePermissions.ensure(this, Feature.WIFI_TRIGGER))
            return;

        mSharedPrefUtil.setWifiEnabled(isEnabled);
        TriggerFeatureSwitch.applyWifi(this, isEnabled);

        updateTile(isEnabled);
    }

    @Override
    public void onStartListening() {
        super.onStartListening();

        if (mSharedPrefUtil == null)
            mSharedPrefUtil = new SharedPrefUtil(this);

        boolean isEnabled = mSharedPrefUtil.isWifiEnabled();
        updateTile(isEnabled);
    }

    private void updateTile(boolean isEnabled) {
        Tile tile = getQsTile();
        if (isEnabled) {
            tile.setState(Tile.STATE_ACTIVE);
        } else {
            tile.setState(Tile.STATE_INACTIVE);
        }
        tile.updateTile();
    }
}