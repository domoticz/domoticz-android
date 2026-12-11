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
}
