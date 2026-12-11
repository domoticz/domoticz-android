package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceFixtures.scene
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks.Companion.ARG_OFF
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks.Companion.ARG_ON
import nl.hnogames.domoticz.ui.device.card.SceneCommand.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SceneCardActionsTest {
    private val m = mapper()

    private fun sceneModel(protected: Boolean = false, timers: Boolean = false, favorite: Int = 0) =
        m.fromScene(scene(type = "Scene", protected = protected, timers = timers, favorite = favorite, idx = 7))

    private fun groupModel(status: String = "On", timers: Boolean = false, favorite: Int = 0) =
        m.fromScene(scene(type = "Group", status = status, timers = timers, favorite = favorite, idx = 9))

    private fun route(model: DeviceUiModel, event: SceneCardEvent, drag: Boolean = false) = SceneCardActions.route(model, event, drag)

    @Test
    fun sceneTapActivates() {
        assertEquals(SceneCommand(Kind.SCENE_CLICK, 7, true), route(sceneModel(), SceneCardEvent.Body))
    }

    @Test
    fun protectedSceneTapStillGoesThroughOnSceneClick() {
        assertEquals(SceneCommand(Kind.SCENE_CLICK, 7, true), route(sceneModel(protected = true), SceneCardEvent.Body))
        assertEquals(
            SceneCommand(Kind.SCENE_CLICK, 7, true),
            route(sceneModel(protected = true), SceneCardEvent.Control(DeviceControl.Activate, ARG_ON))
        )
    }

    @Test
    fun activateButtonActivates() {
        assertEquals(SceneCommand(Kind.SCENE_CLICK, 7, true), route(sceneModel(), SceneCardEvent.Control(DeviceControl.Activate, ARG_ON)))
    }

    @Test
    fun groupTapOpensTheDetailSheet() {
        assertEquals(SceneCommand(Kind.DETAILS, 9), route(groupModel(), SceneCardEvent.Body))
    }

    @Test
    fun groupOnAndOff() {
        assertEquals(SceneCommand(Kind.SCENE_CLICK, 9, true), route(groupModel(), SceneCardEvent.Control(DeviceControl.OnOff, ARG_ON)))
        assertEquals(SceneCommand(Kind.SCENE_CLICK, 9, false), route(groupModel(), SceneCardEvent.Control(DeviceControl.OnOff, ARG_OFF)))
    }

    @Test
    fun controlsOfTheWrongFamilyDoNothing() {
        assertEquals(SceneCommand.NONE, route(groupModel(), SceneCardEvent.Control(DeviceControl.Activate, ARG_ON)))
        assertEquals(SceneCommand.NONE, route(sceneModel(), SceneCardEvent.Control(DeviceControl.OnOff, ARG_OFF)))
        assertEquals(SceneCommand.NONE, route(sceneModel(), SceneCardEvent.Control(DeviceControl.Switch(true), 1)))
    }

    @Test
    fun longPressOpensTheMenuWhenDragIsOff() {
        assertEquals(SceneCommand(Kind.MENU, 7), route(sceneModel(), SceneCardEvent.LongPress, drag = false))
        assertEquals(SceneCommand(Kind.MENU, 9), route(groupModel(), SceneCardEvent.LongPress, drag = false))
        assertEquals(SceneMenuItem.INFO, SceneCardActions.menu(sceneModel()).first())
        assertEquals(SceneCommand(Kind.DETAILS, 7), route(sceneModel(), SceneCardEvent.Menu(SceneMenuItem.INFO)))
    }

    @Test
    fun longPressWithDragOnDoesNothing() {
        assertEquals(SceneCommand.NONE, route(sceneModel(), SceneCardEvent.LongPress, drag = true))
        assertEquals(SceneCommand.NONE, route(groupModel(), SceneCardEvent.LongPress, drag = true))
    }

    @Test
    fun overflowMenuWithoutTimers() {
        assertEquals(listOf(SceneMenuItem.INFO, SceneMenuItem.LOG, SceneMenuItem.FAVORITE), SceneCardActions.menu(sceneModel()))
        assertEquals(listOf(SceneMenuItem.INFO, SceneMenuItem.LOG, SceneMenuItem.FAVORITE), SceneCardActions.menu(groupModel()))
    }

    @Test
    fun overflowMenuWithTimers() {
        val expected = listOf(SceneMenuItem.INFO, SceneMenuItem.LOG, SceneMenuItem.TIMERS, SceneMenuItem.FAVORITE)
        assertEquals(expected, SceneCardActions.menu(sceneModel(timers = true)))
        assertEquals(expected, SceneCardActions.menu(groupModel(timers = true)))
    }

    @Test
    fun menuItemsRoute() {
        val model = sceneModel(timers = true)
        assertEquals(SceneCommand(Kind.DETAILS, 7), route(model, SceneCardEvent.Menu(SceneMenuItem.INFO)))
        assertEquals(SceneCommand(Kind.LOG, 7), route(model, SceneCardEvent.Menu(SceneMenuItem.LOG)))
        assertEquals(SceneCommand(Kind.TIMERS, 7), route(model, SceneCardEvent.Menu(SceneMenuItem.TIMERS)))
        assertEquals(SceneCommand.NONE, route(sceneModel(), SceneCardEvent.Menu(SceneMenuItem.TIMERS)))
        // the menu works with drag on as well
        assertEquals(SceneCommand(Kind.LOG, 9), route(groupModel(), SceneCardEvent.Menu(SceneMenuItem.LOG), drag = true))
    }

    @Test
    fun favouriteTogglesTheCurrentState() {
        assertEquals(SceneCommand(Kind.LIKE, 7, true), route(sceneModel(favorite = 0), SceneCardEvent.Menu(SceneMenuItem.FAVORITE)))
        assertEquals(SceneCommand(Kind.LIKE, 9, false), route(groupModel(favorite = 1), SceneCardEvent.Menu(SceneMenuItem.FAVORITE)))
    }

    @Test
    fun favouriteLabelFollowsTheState() {
        assertEquals(R.string.add_to_dashboard, SceneCardActions.labelRes(SceneMenuItem.FAVORITE, sceneModel(favorite = 0)))
        assertEquals(R.string.remove_from_dashboard, SceneCardActions.labelRes(SceneMenuItem.FAVORITE, sceneModel(favorite = 1)))
        assertEquals(R.string.timers, SceneCardActions.labelRes(SceneMenuItem.TIMERS, sceneModel()))
        assertEquals(R.string.details, SceneCardActions.labelRes(SceneMenuItem.INFO, sceneModel()))
    }

    @Test
    fun withFavoriteUpdatesTheFlagOnly() {
        val model = sceneModel(favorite = 0)
        val fav = model.withFavorite(true)
        assertEquals(true, fav.isFavorite)
        assertEquals(model.copy(isFavorite = true), fav)
        assertSame(model, model.withFavorite(false))
    }

    @Test
    fun menuIconFollowsTheFavouriteState() {
        val dz = nl.hnogames.domoticzapi.R.drawable.dz_star
        val fill = nl.hnogames.domoticzapi.R.drawable.dz_star_fill
        assertEquals(dz, SceneCardActions.iconRes(SceneMenuItem.FAVORITE, sceneModel(favorite = 0)))
        assertEquals(fill, SceneCardActions.iconRes(SceneMenuItem.FAVORITE, sceneModel(favorite = 1)))
        assertEquals(nl.hnogames.domoticzapi.R.drawable.dz_info, SceneCardActions.iconRes(SceneMenuItem.INFO, sceneModel(favorite = 1)))
        assertEquals(nl.hnogames.domoticzapi.R.drawable.dz_schedule, SceneCardActions.iconRes(SceneMenuItem.TIMERS, sceneModel()))
    }

    @Test
    fun onlyAFavouritedFavouriteItemIsHighlighted() {
        for (item in SceneMenuItem.values()) {
            assertEquals("$item", item == SceneMenuItem.FAVORITE, SceneCardActions.isHighlighted(item, sceneModel(favorite = 1)))
            assertEquals("$item", false, SceneCardActions.isHighlighted(item, sceneModel(favorite = 0)))
        }
    }

    @Test
    fun rowsAreBuiltFromTheSceneMenu() {
        val model = groupModel(timers = true, favorite = 1)
        val rows = SceneCardActions.menu(model).map { SceneCardActions.row(it, model) }
        assertEquals(listOf(DeviceMenuItem.INFO, DeviceMenuItem.LOG, DeviceMenuItem.TIMERS, DeviceMenuItem.FAVORITE), rows.map { it.item })
        assertEquals(true, rows.last().highlighted)
        assertEquals(R.string.remove_from_dashboard, rows.last().label)
    }

    private fun mixedGroupModel() = m.fromScene(scene(type = "Group", status = "Mixed", idx = 9))

    private fun tile(model: DeviceUiModel, event: SceneCardEvent, drag: Boolean = false) =
        SceneCardActions.route(model, event, drag, Density.TILE)

    @Test
    fun tileLongPressOpensDetails() {
        assertEquals(SceneCommand(Kind.DETAILS, 7), tile(sceneModel(), SceneCardEvent.LongPress))
        assertEquals(SceneCommand(Kind.DETAILS, 9), tile(groupModel(), SceneCardEvent.LongPress))
        // a row does the same
        assertEquals(SceneCommand(Kind.MENU, 7), route(sceneModel(), SceneCardEvent.LongPress))
    }

    @Test
    fun tileLongPressWhileDraggingDoesNothing() {
        assertEquals(SceneCommand.NONE, tile(sceneModel(), SceneCardEvent.LongPress, drag = true))
        assertEquals(SceneCommand.NONE, tile(groupModel(), SceneCardEvent.LongPress, drag = true))
    }

    @Test
    fun tileGroupTapSwitchesToOpposite() {
        assertEquals(SceneCommand(Kind.SCENE_CLICK, 9, false), tile(groupModel("On"), SceneCardEvent.Body))
        assertEquals(SceneCommand(Kind.SCENE_CLICK, 9, true), tile(groupModel("Off"), SceneCardEvent.Body))
        // a row group opens the detail sheet
        assertEquals(SceneCommand(Kind.DETAILS, 9), route(groupModel("On"), SceneCardEvent.Body))
    }

    @Test
    fun tileMixedGroupTapSwitchesOn() {
        assertEquals(true, mixedGroupModel().isMixed)
        assertEquals(SceneCommand(Kind.SCENE_CLICK, 9, true), tile(mixedGroupModel(), SceneCardEvent.Body))
    }

    @Test
    fun tileSceneTapStillActivates() {
        assertEquals(SceneCommand(Kind.SCENE_CLICK, 7, true), tile(sceneModel(), SceneCardEvent.Body))
    }

    @Test
    fun theTileDefaultIsTheRow() {
        for (event in listOf(SceneCardEvent.Body, SceneCardEvent.LongPress))
            for (model in listOf(sceneModel(), groupModel()))
                assertEquals(route(model, event), SceneCardActions.route(model, event, false, Density.ROW))
    }
}
