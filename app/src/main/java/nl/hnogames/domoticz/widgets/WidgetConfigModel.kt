package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.routines.engine.OldPin
import nl.hnogames.domoticz.ui.device.GraphSensorResolver
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.widgets.data.WidgetEntity
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.DomoticzIcons
import nl.hnogames.domoticzapi.DomoticzValues
import nl.hnogames.domoticzapi.Utils.ServerMatch

/** One selectable row of the widget setup list: a device, a scene or a group. */
data class ConfigItem(
    val idx: Int,
    val name: String,
    val type: String,
    val isScene: Boolean,
    val isProtected: Boolean,
    /** The raw JSON the row was built from; seeds the widget's cache. */
    val json: String?,
    /** The app's icon pair for this device, scene or group: the same one the widget shows (see [WidgetContent.iconRes]). */
    val icon: DomoticzIcons.DeviceIcon? = null,
    /** Which of the pair the widget shows now. */
    val iconOn: Boolean = false,
    /** The graph sensor of the device ("temp", "counter", ...), null when it has no graph: what a graph widget can show. */
    val sparkSensor: String? = null
) {
    companion object {
        @JvmStatic
        fun fromDevice(d: DevicesInfo): ConfigItem {
            val type = d.type ?: ""
            return ConfigItem(
                d.idx, d.name ?: "", type, isSceneType(type), d.isProtected, WidgetCache.cacheJson(d),
                DomoticzIcons.getDeviceIcon(d), d.statusBoolean, sparkSensorOf(d.type, d.subType)
            )
        }

        /** The sensor of the device's graph (the one of its sparkline) when the graph screen knows it; null for a switch, text and the like. */
        @JvmStatic
        fun sparkSensorOf(type: String?, subType: String?): String? =
            GraphSensorResolver.forSparkline(type, subType)?.takeIf { GraphRange.typeFor(it) != null }

        @JvmStatic
        fun fromScene(s: SceneInfo): ConfigItem {
            // the widget handles a scene as a device; its icon comes from the same conversion
            val asDevice = WidgetCache.sceneToDevice(s)
            return ConfigItem(
                s.idx, s.name ?: "", s.type ?: "", true, s.isProtected, WidgetCache.cacheJson(s),
                DomoticzIcons.getDeviceIcon(asDevice), asDevice.statusBoolean
            )
        }

        @JvmStatic
        fun isSceneType(type: String?): Boolean =
            type == DomoticzValues.Scene.Type.SCENE || type == DomoticzValues.Scene.Type.GROUP
    }
}

/** What the setup screen writes into the widget row for one pick. */
data class WidgetSelection(
    val entityIdx: Int,
    val entityName: String,
    val entityType: String,
    val isScene: Boolean,
    val serverId: String?,
    val serverName: String?,
    val password: String?,
    val cacheJson: String?
)

/** Pure decisions of the widget setup screen. */
object WidgetConfigModel {
    /**
     * The entity fields for [item] picked on [server]. Scenes and groups set [WidgetSelection.isScene]. The passcode is
     * kept only for a protected item and when something was typed; it is never part of any log line.
     */
    @JvmStatic
    fun select(item: ConfigItem, server: ServerInfo, password: String?): WidgetSelection =
        WidgetSelection(
            entityIdx = item.idx,
            entityName = item.name,
            entityType = item.type,
            isScene = item.isScene,
            serverId = server.serverUniqueId,
            serverName = server.serverName,
            password = if (item.isProtected && !password.isNullOrEmpty()) password else null,
            cacheJson = item.json?.takeIf { it.isNotEmpty() }
        )

    /** The widget picker provider of the graph widget (see [WidgetIds.GRAPH_PROVIDER]): its setup lists sensors and a range. */
    @JvmStatic
    fun isGraphProvider(providerClassName: String?): Boolean = providerClassName == WidgetIds.GRAPH_PROVIDER

    /** What the setup screen lists: everything for a device widget; for a graph widget only the devices that have a graph (no scenes). */
    @JvmStatic
    fun listFor(items: List<ConfigItem>, graph: Boolean): List<ConfigItem> =
        if (graph) items.filter { !it.isScene && it.sparkSensor != null } else items

    /** The ranges the setup offers for [item], in order: day, week and month as far as its sensor has them. */
    @JvmStatic
    fun graphRanges(item: ConfigItem?): List<GraphRange> = GraphWidgetSpec.rangesFor(item?.sparkSensor)

    /** [wanted] when [item] has that range, else [GraphRange.DAY]. */
    @JvmStatic
    fun graphRange(item: ConfigItem?, wanted: GraphRange?): GraphRange =
        wanted?.takeIf { it in graphRanges(item) } ?: GraphRange.DAY

    /**
     * The range the setup screen holds. Without a picked [item] (the list is still loading on a reconfigure) [wanted] stays,
     * so a saved week or month is not reset; once an item is picked it is clamped as [graphRange].
     */
    @JvmStatic
    fun rangeHeld(item: ConfigItem?, wanted: GraphRange?): GraphRange =
        if (item == null) wanted ?: GraphRange.DAY else graphRange(item, wanted)

    /**
     * The row of a graph widget for [item] picked on [server]: kind "graph", the spec (sensor, range and the unit fields of the
     * device) as custom value, no passcode and no cache (the first fetch fills it). Null for an item without a graph.
     * Layout and theme of a [previous] row are kept.
     */
    @JvmStatic
    fun graphEntity(widgetId: Int, item: ConfigItem, server: ServerInfo, range: GraphRange?, now: Long, previous: WidgetEntity?): WidgetEntity? {
        if (item.isScene) return null
        val spec = GraphWidgetSpec.of(item.sparkSensor, graphRange(item, range), GraphWidgetSpec.unitHints(item.json)) ?: return null
        val entity = WidgetEntity(
            widgetId, item.idx, item.name, item.type, false,
            previous?.layoutStyle ?: "auto", previous?.themeStyle ?: "auto", now, null, spec.toJson()
        )
        entity.kind = WidgetKind.GRAPH
        entity.serverId = server.serverUniqueId
        entity.serverName = server.serverName
        return entity
    }

    /** The position in [items] of the entity a widget already shows; -1 when it is not in the list. */
    @JvmStatic
    fun preselect(items: List<ConfigItem>, entityIdx: Int?, isScene: Boolean): Int {
        if (entityIdx == null) return -1
        return items.indexOfFirst { it.idx == entityIdx && it.isScene == isScene }
    }

    /** The server picker only makes sense with multi-server on and a real choice. */
    @JvmStatic
    fun showServerPicker(multiServerEnabled: Boolean, enabledServerCount: Int): Boolean =
        multiServerEnabled && enabledServerCount > 1

    /**
     * The index in [servers] shown first: the widget's pinned server (id, then name); a widget without a pin follows
     * [active]; a pinned server that is gone falls back to [active] too, so it can be fixed by picking a server.
     * -1 only when [servers] is empty.
     */
    @JvmStatic
    fun initialServerIndex(servers: List<ServerInfo>, pinnedId: String?, pinnedName: String?, active: ServerInfo?): Int {
        if (servers.isEmpty()) return -1
        val pinned = ServerMatch.indexOf(servers, pinnedId, pinnedName)
        if (pinned >= 0) return pinned
        if (active != null) {
            val a = ServerMatch.indexOf(servers, active.serverUniqueId, active.serverName)
            if (a >= 0) return a
        }
        return 0
    }

    /**
     * Whether the widget's stored entity and passcode apply to the server shown first: its pinned server really
     * matched, or the row has no pin at all (a legacy row following the active server). When the pinned server is
     * gone and the screen fell back to another one, nothing is preselected and no passcode is reused.
     */
    @JvmStatic
    fun storedPickApplies(servers: List<ServerInfo>, pinnedId: String?, pinnedName: String?): Boolean {
        if (pinnedId.isNullOrEmpty() && pinnedName.isNullOrEmpty()) return true
        return ServerMatch.indexOf(servers, pinnedId, pinnedName) >= 0
    }

    /**
     * The custom value of the widget's previous row survives only while the pick is the same entity on the same
     * server; a different entity gets none.
     */
    @JvmStatic
    fun keptCustomValue(previous: WidgetEntity?, pick: WidgetSelection, pickOld: OldPin? = null): String? {
        if (previous == null) return null
        val same = previous.entityIdx == pick.entityIdx && previous.isScene == pick.isScene &&
            (previous.serverId == pick.serverId && previous.serverName == pick.serverName ||
                pickOld?.means(previous.serverId, previous.serverName) == true)
        return if (same) previous.customValue else null
    }

    /** What the setup screen does once the store reports back from a save. */
    @JvmStatic
    fun saveOutcome(saved: Boolean): SaveOutcome =
        if (saved) SaveOutcome(finish = true, resultOk = true, showError = false, enableSave = false)
        else SaveOutcome(finish = false, resultOk = false, showError = true, enableSave = true)
}

/** Screen reaction to a finished save: leave with RESULT_OK, or stay open (RESULT_CANCELED), tell the user and re-enable Save. */
data class SaveOutcome(val finish: Boolean, val resultOk: Boolean, val showError: Boolean, val enableSave: Boolean)
