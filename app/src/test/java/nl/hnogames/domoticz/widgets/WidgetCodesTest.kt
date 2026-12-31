package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticzapi.Utils.LoginVault
import nl.hnogames.domoticzapi.Utils.LoginVaults
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        override fun newestKey() = if (key == null) 0 else 1
        override fun hasKey(number: Int) = number == 1 && key != null
        override fun createKey(number: Int) {
            key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        }

        override fun encrypt(number: Int, plain: ByteArray, boundTo: ByteArray): LoginVault.Box {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(boundTo)
            val data = cipher.doFinal(plain)
            iv = cipher.iv
            sealed = data
            return LoginVault.Box(cipher.iv, data)
        }

        // the box does not show its content outside its package, so the last one is kept here
        private lateinit var iv: ByteArray
        private lateinit var sealed: ByteArray

        override fun decrypt(number: Int, box: LoginVault.Box, boundTo: ByteArray): ByteArray {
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

    @Test fun aSaveAddsNoCodeOfItsOwn() {
        assertNull(WidgetCodes.toStore(null, stored, true))
        assertNull(WidgetCodes.toStore(null, "1234", true))
        assertNull(WidgetCodes.toStore(null, null, true))
    }
}
