package nl.hnogames.domoticz.adapters

import nl.hnogames.domoticz.interfaces.switchesClickListener
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticz.ui.device.card.DeviceCommand
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class DeviceCardDispatcherTest {
    private val calls = ArrayList<String>()

    /** A listener that records the name of every call, default methods included. */
    private val listener: switchesClickListener = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(switchesClickListener::class.java)
    ) { _, method, _ ->
        calls.add(method.name)
        if (method.returnType == Boolean::class.javaPrimitiveType) false else null
    } as switchesClickListener

    private val dispatcher = DeviceCardDispatcher(null, listener) { _, _ -> }
    private val device = DeviceFixtures.device(idx = 12)

    @Test
    fun aSetpointWithoutAValueIsNeverSent() {
        dispatcher.dispatch(device, DeviceCommand(DeviceCommand.Kind.SETPOINT_SET, 12))
        dispatcher.dispatch(device, DeviceCommand(DeviceCommand.Kind.SETPOINT_SET, 12, flag = true, value = Double.NaN))
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun aSetpointWithAValueIsSent() {
        dispatcher.dispatch(device, DeviceCommand(DeviceCommand.Kind.SETPOINT_SET, 12, value = 21.5))
        assertEquals(listOf("onSetpointChange"), calls)
    }

    @Test
    fun aColourPresetReachesTheListenerWithItsValue() {
        val args = ArrayList<List<Any?>>()
        val recording: switchesClickListener = Proxy.newProxyInstance(
            javaClass.classLoader, arrayOf(switchesClickListener::class.java)
        ) { _, method, a ->
            if (method.name == "onColorPreset") args.add(listOf(a[1], a[2]))
            null
        } as switchesClickListener
        val d = DeviceCardDispatcher(null, recording) { _, _ -> }
        d.dispatch(device, DeviceCommand(DeviceCommand.Kind.COLOR_PRESET, 12, arg = 0xFF336699.toInt()))
        d.dispatch(device, DeviceCommand(DeviceCommand.Kind.COLOR_PRESET, 12, arg = 40, flag = true))
        assertEquals(listOf(listOf<Any?>(0xFF336699.toInt(), false), listOf<Any?>(40, true)), args)
    }
}
