package nl.hnogames.domoticz.service.tiles;

import nl.hnogames.domoticz.routines.StarterKind;
import nl.hnogames.domoticz.ui.routines.KindMaster;
import nl.hnogames.domoticz.billing.EntitlementRepository;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.TilePermissions;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;

public class BluetoothTileService extends TileService {
    private SharedPrefUtil mSharedPrefUtil;

    @Override
    public void onClick() {
        super.onClick();

        if (mSharedPrefUtil == null)
            mSharedPrefUtil = new SharedPrefUtil(this);

        boolean isEnabled = !mSharedPrefUtil.isBluetoothEnabled();
        if (isEnabled) {
            if (!EntitlementRepository.isPremium()) {
                UsefulBits.showPremiumToast(this, getString(R.string.category_bluetooth));
                return;
            }
        }

        if (isEnabled && !TilePermissions.ensure(this, Feature.BLUETOOTH_TRIGGER))
            return;

        KindMaster.set(this, StarterKind.BLUETOOTH, isEnabled);
        updateTile(isEnabled);
    }

    @Override
    public void onStartListening() {
        super.onStartListening();

        if (mSharedPrefUtil == null)
            mSharedPrefUtil = new SharedPrefUtil(this);

        boolean isEnabled = mSharedPrefUtil.isBluetoothEnabled();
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