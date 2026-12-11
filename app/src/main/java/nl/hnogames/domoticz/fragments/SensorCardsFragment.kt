package nl.hnogames.domoticz.fragments

import android.content.Context
import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import com.google.common.reflect.TypeToken
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.adapters.DeviceCardListAdapter
import nl.hnogames.domoticz.ads.AdSlot
import nl.hnogames.domoticz.app.DomoticzRecyclerFragment
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.helpers.SimpleItemTouchHelperCallback
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener
import nl.hnogames.domoticz.interfaces.switchesClickListener
import nl.hnogames.domoticz.ui.DeviceDetailDialogs
import nl.hnogames.domoticz.ui.SensorLogs
import nl.hnogames.domoticz.ui.ThermostatCommands
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.LogKind
import nl.hnogames.domoticz.ui.device.card.DeviceCardModels
import nl.hnogames.domoticz.ui.device.detail.DetailIntent
import nl.hnogames.domoticz.ui.device.detail.DetailLookup
import nl.hnogames.domoticz.ui.device.detail.DetailObservers
import nl.hnogames.domoticz.ui.device.detail.DeviceDetailHost
import nl.hnogames.domoticz.ui.device.detail.DeviceDetailSheet
import nl.hnogames.domoticz.ui.filterbar.FilterSet
import nl.hnogames.domoticz.utils.CameraUtil
import nl.hnogames.domoticz.utils.SerializableManager
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver
import nl.hnogames.domoticzapi.Utils.ServerUtil

/**
 * A page of sensors as device tiles (Temperature, Utilities, Weather), modelled on [Switches]: the devices come from
 * `getdevices` with the page's filter, the tiles, sparklines, drag sort, ad, search and detail sheet are the ones of the
 * other card pages, and the sensors' own commands (setpoint, evohome, mode) go through [ThermostatCommands].
 * A page only names its filter, cache key, title, log kind and adapter.
 */
abstract class SensorCardsFragment : DomoticzRecyclerFragment(), DomoticzFragmentListener, switchesClickListener, DeviceDetailHost {
    /** The `filter` of the getdevices call. */
    protected abstract val deviceFilter: String

    /** The cache key of the last list; not shared with the legacy pages, which cached other classes under their keys. */
    protected abstract val cacheKey: String

    @get:StringRes
    protected abstract val title: Int

    protected abstract val logKind: LogKind

    protected abstract fun createAdapter(context: Context, serverUtil: ServerUtil, data: ArrayList<DevicesInfo>): DeviceCardListAdapter

    private var ctx: Context? = null
    private var adapter: DeviceCardListAdapter? = null
    private var devices: ArrayList<DevicesInfo>? = null
    private var layoutState: Parcelable? = null
    private var filter = ""
    private var touchHelper: ItemTouchHelper? = null
    private val detailObservers = DetailObservers()
    private var thermostat: ThermostatCommands? = null

    override fun createLayoutManager(): RecyclerView.LayoutManager = createTileLayoutManager()

    override fun onAttach(context: Context) {
        super.onAttach(context)
        onAttachFragment(this)
        ctx = context
        setActionbar(getString(title))
    }

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onActivityCreated(savedInstanceState: Bundle?) {
        onAttachFragment(this)
        super.onActivityCreated(savedInstanceState)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = super.onCreateView(inflater, container, savedInstanceState)
        showFilterChips(FilterSet.NONE) // search only
        return view
    }

    override fun onDestroyView() {
        touchHelper?.attachToRecyclerView(null)
        adapter?.onDestroy()
        // the view is recreated with a new RecyclerView: adapter and touch helper are rebuilt for it
        adapter = null
        detailObservers.reset()
        touchHelper = null
        super.onDestroyView()
    }

    override fun onConnectionOk() {
        showSpinner(true)
        loadDevices()
    }

    override fun onConnectionFailed() {
        loadDevices()
    }

    override fun refreshFragment() {
        startSwipeRefreshing()
        loadDevices()
    }

    // region device detail host

    override fun detailLookup(key: DeviceKey): DetailLookup = adapter?.lookup(key) ?: DetailLookup.Loading

    override fun onDetailIntent(key: DeviceKey, intent: DetailIntent) {
        adapter?.onDetailIntent(key, intent)
    }

    override fun detailObservers(): DetailObservers = detailObservers

    override fun detailClosesWhenUnfavorited(): Boolean = false

    override fun onDetailsRequested(device: DevicesInfo?) {
        if (device != null) DeviceDetailSheet.show(this, DeviceCardModels.keyOf(device))
    }

    // endregion

    // region loading

    private fun loadDevices() {
        val context = ctx ?: return
        try {
            startSwipeRefreshing()
            val manager = gridView?.layoutManager
            if (!devices.isNullOrEmpty() && manager != null) layoutState = manager.onSaveInstanceState()
            val type = object : TypeToken<ArrayList<DevicesInfo>>() {}.type
            SerializableManager.readSerializedObject(
                context, cacheKey, type,
                SerializableManager.JsonCacheCallback<ArrayList<DevicesInfo>> { cached ->
                    if (cached != null) createListView(cached)
                    StaticHelper.getDomoticz(context).getDevices(object : DevicesReceiver {
                        override fun onReceiveDevices(received: ArrayList<DevicesInfo>) {
                            devices = received
                            SerializableManager.saveSerializable(context, received, cacheKey)
                            successHandling(received.toString(), false)
                            createListView(received)
                        }

                        override fun onReceiveDevice(device: DevicesInfo?) {
                        }

                        override fun onError(error: Exception) {
                            errorHandling(error)
                        }
                    }, 0, deviceFilter)
                })
        } catch (ex: Exception) {
            errorHandling(ex)
        }
    }

    private fun createListView(list: ArrayList<DevicesInfo>) {
        val context = ctx
        if (view == null || context == null) return
        try {
            val withAd = addAd(list)
            val current = adapter
            if (current == null) {
                val created = createAdapter(context, getServerUtil(), withAd)
                created.setSparkVisibleGate { isResumed && userVisibleHint }
                created.setDetailObservers(detailObservers)
                created.setTileMode(true)
                gridView.adapter = created
                adapter = created
            } else {
                current.setData(withAd)
                current.notifyDataSetChanged()
            }
            updateDragging()
            mSwipeRefreshLayout.isRefreshing = false
            mSwipeRefreshLayout.setOnRefreshListener { loadDevices() }
            layoutState?.let { gridView.layoutManager?.onRestoreInstanceState(it) }
            Filter(filter)
        } catch (ex: Exception) {
            errorHandling(ex)
        }
        showSpinner(false)
    }

    private fun addAd(list: ArrayList<DevicesInfo>): ArrayList<DevicesInfo> =
        AdSlot.withAd(list, EntitlementRepository.showAds(), { AdSlot.isAd(it.idx) }) {
            DevicesInfo().apply {
                idx = AdSlot.ADS_IDX
                name = "Ads"
                type = "advertisement"
                description = "Advertisement"
                favoriteBoolean = true
                setIsProtected(false)
                statusBoolean = false
            }
        } ?: list

    // endregion

    // region sort and search

    /** Dragging is on for the whole list (no search text) when custom sorting is enabled and unlocked. */
    private fun dragAllowed(text: String?): Boolean =
        text.isNullOrEmpty() && mSharedPrefs.enableCustomSorting() && !mSharedPrefs.isCustomSortingLocked

    private fun updateDragging() = applyDragging(dragAllowed(filter))

    private fun applyDragging(allowed: Boolean) {
        val current = adapter ?: return
        if (allowed) {
            val helper = touchHelper ?: ItemTouchHelper(
                SimpleItemTouchHelperCallback(current, true) { holder -> current.onHoldReleased(holder) }
            ).also { touchHelper = it }
            helper.attachToRecyclerView(gridView)
        } else {
            touchHelper?.attachToRecyclerView(null)
        }
        current.setDragEnabled(allowed)
    }

    override fun Filter(text: String?) {
        filter = text.orEmpty()
        try {
            val current = adapter
            if (current != null) {
                applyDragging(dragAllowed(text))
                current.filter.filter(text)
                current.notifyDataSetChanged()
            }
            super.Filter(text)
        } catch (ex: Exception) {
            ex.printStackTrace()
        }
    }

    // endregion

    // region commands

    private fun thermostatCommands(): ThermostatCommands = thermostat ?: ThermostatCommands(
        ctx!!, { frameLayout }, { activity },
        { getCurrentUser(ctx, StaticHelper.getDomoticz(ctx)) },
        { result ->
            successHandling(result, false)
            loadDevices()
        },
        { error -> errorHandling(error) },
        { refreshFragment() }
    ).also { thermostat = it }

    override fun onSetpointChange(device: DevicesInfo, value: Double, evohome: Boolean) {
        if (value.isNaN()) return
        addDebugText("onSetpointChange")
        thermostatCommands().setpoint(device, value, evohome)
    }

    override fun onFollowSchedule(device: DevicesInfo) {
        addDebugText("onFollowSchedule")
        thermostatCommands().followSchedule(device)
    }

    override fun OnModeChanged(utility: DevicesInfo, id: Int, mode: String?) {
        addDebugText("OnModeChanged")
        addDebugText("Set idx ${utility.idx} to $mode")
        thermostatCommands().mode(utility, id)
    }

    override fun onLikeButtonClick(device: DevicesInfo, checked: Boolean) {
        changeFavorite(device, checked)
    }

    private fun changeFavorite(device: DevicesInfo, isFavorite: Boolean) {
        val context = ctx ?: return
        val user = getCurrentUser(context, StaticHelper.getDomoticz(context))
        if (user != null && user.rights <= 1) {
            message(R.string.security_no_rights)
            refreshFragment()
            return
        }
        addDebugText("changeFavorite")
        addDebugText("Set idx ${device.idx} favorite to $isFavorite")
        // show the new state at once; reverted when the server does not take it
        adapter?.setFavorite(DeviceCardModels.keyOf(device), isFavorite)
        val shown = context.getString(if (isFavorite) R.string.favorite_added else R.string.favorite_removed)
        UsefulBits.showSnackbar(context, frameLayout, "${device.name} $shown", Snackbar.LENGTH_SHORT)
        (activity as? MainActivity)?.Talk(if (isFavorite) R.string.favorite_added else R.string.favorite_removed)

        val action = if (isFavorite) DomoticzValues.Device.Favorite.ON else DomoticzValues.Device.Favorite.OFF
        StaticHelper.getDomoticz(context).setAction(
            device.idx, DomoticzValues.Json.Url.Set.FAVORITE, action, 0, null,
            object : setCommandReceiver {
                override fun onReceiveResult(result: String) {
                    if (result.contains("WRONG CODE")) {
                        revertFavorite(device, isFavorite, R.string.security_wrong_code)
                    } else if (DomoticzValues.Result.ERROR.equals(result, ignoreCase = true)) {
                        revertFavorite(device, isFavorite, R.string.error_favorite)
                    } else {
                        successHandling(result, false)
                        device.favoriteBoolean = isFavorite
                        // the list may hold a newer object than device after a refresh
                        devices?.firstOrNull { it.idx == device.idx }?.favoriteBoolean = isFavorite
                        adapter?.updateDevice(device)
                    }
                }

                override fun onError(error: Exception) {
                    revertFavorite(device, isFavorite, R.string.error_favorite)
                }
            })
    }

    private fun revertFavorite(device: DevicesInfo, isFavorite: Boolean, messageRes: Int) {
        device.favoriteBoolean = !isFavorite
        adapter?.updateDevice(device)
        message(messageRes)
    }

    private fun message(resId: Int) {
        UsefulBits.showSnackbar(ctx, frameLayout, resId, Snackbar.LENGTH_SHORT)
        (activity as? MainActivity)?.Talk(resId)
    }

    override fun onLogButtonClick(device: DevicesInfo) {
        val context = ctx ?: return
        SensorLogs.show(context, frameLayout, activity, device, logKind)
    }

    override fun onNotificationButtonClick(device: DevicesInfo) {
        DeviceDetailDialogs.showNotifications(ctx, frameLayout, activity, device)
    }

    override fun onTimerButtonClick(device: DevicesInfo) {
        DeviceDetailDialogs.showTimers(ctx, frameLayout, activity, device)
    }

    override fun onCameraFullScreenClick(device: DevicesInfo, name: String?) {
        CameraUtil.ProcessImage(ctx, device.cameraIdx, name)
    }

    /** A long press is the Details sheet, as on every tile. */
    override fun onItemLongClicked(device: DevicesInfo): Boolean {
        onDetailsRequested(device)
        return true
    }

    override fun onItemClicked(v: View?, position: Int) {
        // the card handles its own tap (see DeviceCardActions)
    }

    // the sensors have no switch, blind, dimmer, colour, selector, state or security controls
    override fun onSwitchClick(device: DevicesInfo, action: Boolean) = refreshCard(device)

    override fun onBlindClick(device: DevicesInfo, action: Int) = refreshCard(device)

    override fun onDimmerChange(device: DevicesInfo, value: Int, selector: Boolean) = refreshCard(device)

    override fun onButtonClick(device: DevicesInfo, action: Boolean) = refreshCard(device)

    override fun onColorButtonClick(device: DevicesInfo) = refreshCard(device)

    override fun onSecurityPanelButtonClick(device: DevicesInfo) = refreshCard(device)

    override fun onStateButtonClick(device: DevicesInfo, itemsRes: Int, itemIds: IntArray?) = refreshCard(device)

    override fun onSelectorChange(device: DevicesInfo, l: Int) = refreshCard(device)

    private fun refreshCard(device: DevicesInfo) {
        adapter?.updateDevice(device)
    }

    // endregion

    // region lifecycle

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun setUserVisibleHint(isVisibleToUser: Boolean) {
        super.setUserVisibleHint(isVisibleToUser)
        // a ViewPager page that becomes the current one: its sparklines were held back while it was a neighbour
        if (isVisibleToUser) adapter?.refreshSparks()
    }

    override fun onResume() {
        super.onResume()
        adapter?.refreshSparks()
    }

    override fun errorHandling(error: Exception?) {
        if (error != null && isAdded) {
            mSwipeRefreshLayout?.isRefreshing = false
            super.errorHandling(error)
        }
    }

    // endregion
}
