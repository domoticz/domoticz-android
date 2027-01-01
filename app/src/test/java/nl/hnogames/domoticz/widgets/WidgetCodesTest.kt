package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.widgets.data.WidgetDao
import nl.hnogames.domoticz.widgets.data.WidgetEntity
import nl.hnogames.domoticzapi.Utils.LoginVault
import nl.hnogames.domoticzapi.Utils.LoginVaults
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class WidgetCodesTest {
    /** Real AES-GCM with one key in memory, in place of the Keystore. */
    private class Keys : LoginVault.Cipher {
        var key: SecretKey? = null
        var cannotSeal = false
        override fun newestKey() = if (key == null) 0 else 1
        override fun hasKey(number: Int) = number == 1 && key != null
        override fun createKey(number: Int) {
            key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        }

        override fun encrypt(number: Int, plain: ByteArray, boundTo: ByteArray): LoginVault.Box {
            check(!cannotSeal)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(boundTo)
            val data = cipher.doFinal(plain)
            boxes[boundTo.decodeToString()] = cipher.iv to data
            return LoginVault.Box(cipher.iv, data)
        }

        // the box does not show its content outside its package, so the last one is kept here
        private val boxes = HashMap<String, Pair<ByteArray, ByteArray>>()

        override fun decrypt(number: Int, box: LoginVault.Box, boundTo: ByteArray): ByteArray {
            val (iv, sealed) = boxes.getValue(boundTo.decodeToString())
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(boundTo)
            return cipher.doFinal(sealed)
        }
    }

    private val id = "0f8fad5b-d9cb-469f-a165-70867728950e"
    private val keys = Keys()
    private lateinit var stored: String

    @Before fun seal() {
        LoginVaults.use(LoginVault(keys))
        stored = "$id/" + LoginVaults.get().seal("widget:$id", LoginVault.Logins(null, null, "1234"))
        LoginVaults.use(LoginVault(keys))
    }

    @After fun reset() = LoginVaults.use(null)

    private fun unreadable() {
        keys.key = null
        LoginVaults.use(LoginVault(keys))
    }

    @Test fun aSealedCodeIsRead() = assertEquals("1234", WidgetCodes.open(stored))

    @Test fun aClearCodeStaysAsItIs() {
        for (code in listOf("1234", "", "v1:1:00:00", "a/b", "$id/1234")) assertEquals(code, WidgetCodes.open(code))
        assertNull(WidgetCodes.open(null))
    }

    /** Never sent to the server as a passcode. */
    @Test fun aCodeSealedInALaterFormatIsNoCode() = assertNull(WidgetCodes.open("$id/v2:whatever:else"))

    @Test fun anUnreadableCodeIsNoCode() {
        unreadable()
        assertNull(WidgetCodes.open(stored))
    }

    @Test fun aSaveKeepsAnUnreadableCodeOfTheSameTarget() {
        unreadable()
        assertEquals(stored, WidgetCodes.toStore(null, stored, true))
        assertNull(WidgetCodes.toStore(null, stored, false))
        assertEquals("9999", WidgetCodes.toStore("9999", stored, true))
    }

    @Test fun aSaveKeepsAReadableCodeOfTheSameTargetOnly() {
        assertEquals(stored, WidgetCodes.toStore(null, stored, true))
        assertEquals("1234", WidgetCodes.toStore(null, "1234", true))
        assertNull(WidgetCodes.toStore(null, stored, false))
        assertNull(WidgetCodes.toStore(null, null, true))
    }

    /** The setup screen picks no code when it cannot read it, and the keys work again before the save. */
    @Test fun aCodeWhichCanBeReadAgainAtTheSaveIsKept() {
        val key = keys.key
        unreadable()
        val picked = WidgetCodes.open(stored)
        assertNull(picked)
        keys.key = key
        LoginVaults.use(LoginVault(keys))
        assertEquals("1234", WidgetCodes.open(stored))
        assertEquals(stored, WidgetCodes.toStore(picked, stored, true))
    }

    @Test fun aSealedCodeComesBack() {
        val sealed = WidgetCodes.seal("5678")!!
        assertTrue(sealed, Regex("[0-9a-f-]{36}/v1:[0-9a-f:]+").matches(sealed))
        LoginVaults.use(LoginVault(keys))
        assertEquals("5678", WidgetCodes.open(sealed))
    }

    @Test fun noCodeAndASealedCodeAreNotSealed() {
        for (value in listOf(null, "", stored, "$id/v2:whatever:else")) assertEquals(value, WidgetCodes.seal(value))
    }

    @Test fun aCodeThePhoneCannotSealStaysClearForLater() {
        keys.cannotSeal = true
        assertEquals("5678", WidgetCodes.seal("5678"))
        val dao = Rows(1 to "5678")
        WidgetCodes.sealStored(dao)
        assertEquals("5678", dao.codes[1])

        keys.cannotSeal = false
        LoginVaults.use(LoginVault(keys))
        WidgetCodes.sealStored(dao)
        assertNotEquals("5678", dao.codes[1])
        assertEquals("5678", WidgetCodes.open(dao.codes[1]))
    }

    @Test fun theStoredCodesAreSealedOnce() {
        val dao = Rows(1 to "5678", 2 to "5678", 3 to null, 4 to "", 5 to stored)
        WidgetCodes.sealStored(dao)
        for (row in listOf(1, 2)) {
            assertNotEquals("5678", dao.codes[row])
            assertEquals("5678", WidgetCodes.open(dao.codes[row]))
        }
        assertEquals(listOf(null, "", stored), listOf(3, 4, 5).map { dao.codes[it] })
        val after = dao.codes.toMap()
        WidgetCodes.sealStored(dao)
        assertEquals(after, dao.codes)
    }

    @Test fun anUnreadableCodeStaysStored() {
        unreadable()
        val dao = Rows(1 to stored)
        WidgetCodes.sealStored(dao)
        assertEquals(stored, dao.codes[1])
    }

    @Test fun aWidgetChangedOrRemovedWhileSealingIsLeftAlone() {
        val dao = Rows(1 to "5678", 2 to "5678")
        dao.afterRead = {
            dao.codes[1] = "0000"
            dao.codes.remove(2)
        }
        WidgetCodes.sealStored(dao)
        assertEquals(mapOf<Int, String?>(1 to "0000"), dao.codes)
    }

    /** The passcode column only; [afterRead] is what happens between the read and the writes. */
    private class Rows(vararg rows: Pair<Int, String?>) : WidgetDao {
        val codes = linkedMapOf(*rows)
        var afterRead = {}

        override fun getAll(): List<WidgetEntity> = codes.map { (id, code) ->
            WidgetEntity().apply {
                widgetId = id
                password = code
            }
        }.also { afterRead() }

        override fun replacePassword(widgetId: Int, old: String, sealed: String) {
            if (codes[widgetId] == old) codes[widgetId] = sealed
        }

        override fun getWidget(widgetId: Int) = error("unused")
        override fun getWidgetLiveData(widgetId: Int) = error("unused")
        override fun getAllWidgets() = error("unused")
        override fun insertWidget(widget: WidgetEntity) = error("unused")
        override fun deleteWidget(widgetId: Int) = error("unused")
        override fun updateTimestamp(widgetId: Int, timestamp: Long) = error("unused")
        override fun updateCache(widgetId: Int, cacheJson: String, cachedAt: Long) = error("unused")
        override fun markAttempt(widgetId: Int, lastAttemptAt: Long, lastErrorCode: Int) = error("unused")
        override fun pinServer(widgetId: Int, serverId: String, serverName: String) = error("unused")
    }

    /** The store and the start need Android to run, so their source is looked at. */
    @Test fun savesAndTheStartSealTheCodes() {
        val source = java.io.File("src/main/java/nl/hnogames/domoticz")
        val save = source.resolve("widgets/data/WidgetStore.kt").readText().substringAfter("fun save(")
            .substringBefore("fun sealStoredCodes(")
        assertTrue(save.indexOf("WidgetCodes.seal(entity.password)") in 0 until save.indexOf(".insertWidget(entity)"))
        val start = source.resolve("app/AppController.java").readText().substringAfter("public void onCreate()")
            .substringBefore("public void HandleSubscriptions()")
        assertTrue("WidgetStore.sealStoredCodes(this);" in start)
    }
}
