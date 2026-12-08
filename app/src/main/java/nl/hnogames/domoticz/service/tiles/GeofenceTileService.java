package nl.hnogames.domoticz.service.tiles;

import nl.hnogames.domoticz.billing.EntitlementRepository;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.TilePermissions;
import nl.hnogames.domoticz.utils.GeoUtils;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;

public class GeofenceTileService extends TileService {
    private SharedPrefUtil mSharedPrefUtil;

    @Override
    public void onClick() {
        super.onClick();

        if (mSharedPrefUtil == null)
            mSharedPrefUtil = new SharedPrefUtil(this);

        boolean isEnabled = !mSharedPrefUtil.isGeofenceEnabled();
        if (isEnabled) {
            if (!EntitlementRepository.isPremium()) {
                UsefulBits.showPremiumToast(this, getString(R.string.geofence));
                return;
            }
        }

        if (isEnabled && !TilePermissions.ensure(this, Feature.GEOFENCE))
            return;

        mSharedPrefUtil.setGeofenceEnabled(isEnabled);
        if (isEnabled)
            new GeoUtils(this, null).AddGeofences();
        else
            new GeoUtils(this, null).RemoveGeofences();
        updateTile(isEnabled);
    }

    @Override
    public void onStartListening() {
        super.onStartListening();

        if (mSharedPrefUtil == null)
            mSharedPrefUtil = new SharedPrefUtil(this);

        boolean isEnabled = mSharedPrefUtil.isGeofenceEnabled();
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