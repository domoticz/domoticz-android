package nl.hnogames.domoticz.billing

import android.content.SharedPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EntitlementRepositoryTest {
    private val day = 24 * 60 * 60 * 1000L
    private val prefs = Prefs()
    private fun store() = PrefsEntitlementStore(prefs)

    @Before fun start() {
        EntitlementRepository.resetForTest()
        EntitlementRepository.paid = false
        EntitlementRepository.load(store())
    }

    @After fun reset() = EntitlementRepository.resetForTest()

    private fun answer(requestDate: Long, present: Boolean, expiry: Long? = null) =
        StoreAnswer(requestDate, present, active = present, expiry = expiry)

    @Test fun nothingKnownIsNeitherPremiumNorPaused() {
        assertFalse(EntitlementRepository.isPremium())
        assertFalse(EntitlementRepository.isPaused())
        assertTrue(EntitlementRepository.isUnknown())
        assertTrue(EntitlementRepository.showAds())
    }

    @Test fun theAnswerIsKnownAgainInANewProcess() {
        EntitlementRepository.apply(answer(day, true, expiry = 30 * day))
        assertEquals(Entitlement(PremiumState.PREMIUM, 30 * day, day), store().load())
        EntitlementRepository.resetForTest()
        EntitlementRepository.paid = false
        EntitlementRepository.load(store())
        assertTrue(EntitlementRepository.isPremium())

        EntitlementRepository.apply(answer(32 * day, true, expiry = 30 * day))
        assertTrue(EntitlementRepository.isPaused())
        assertFalse(EntitlementRepository.isPremium())
        assertEquals(PremiumState.FREE, store().load().state)
    }

    @Test fun aChangeOfThePauseIsToldOnce() {
        var told = 0
        EntitlementRepository.onPausedChange = Runnable { told++ }
        EntitlementRepository.apply(answer(day, true, expiry = 30 * day))
        assertEquals(0, told)
        EntitlementRepository.apply(answer(32 * day, false))
        EntitlementRepository.apply(answer(33 * day, false))
        assertEquals(1, told)
        EntitlementRepository.apply(answer(34 * day, true, expiry = 60 * day))
        assertEquals(2, told)
    }

    @Test fun thePaidVersionIsAlwaysPremium() {
        EntitlementRepository.paid = true
        EntitlementRepository.apply(answer(day, false))
        assertTrue(EntitlementRepository.isPremium())
        assertFalse(EntitlementRepository.isPaused())
        assertFalse(EntitlementRepository.showAds())
    }

    private class Prefs : SharedPreferences {
        val map = HashMap<String, Any?>()
        override fun getAll(): Map<String, *> = HashMap(map)
        override fun getString(key: String, d: String?) = map[key] as? String ?: d
        override fun getStringSet(key: String, d: MutableSet<String>?) = d
        override fun getInt(key: String, d: Int) = map[key] as? Int ?: d
        override fun getLong(key: String, d: Long) = map[key] as? Long ?: d
        override fun getFloat(key: String, d: Float) = map[key] as? Float ?: d
        override fun getBoolean(key: String, d: Boolean) = map[key] as? Boolean ?: d
        override fun contains(key: String) = key in map
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            val changes = ArrayList<() -> Unit>()
            fun change(block: () -> Unit) = apply { changes.add(block) }
            override fun putString(key: String, v: String?) = change { map[key] = v }
            override fun putStringSet(key: String, v: MutableSet<String>?) = change { map[key] = v }
            override fun putInt(key: String, v: Int) = change { map[key] = v }
            override fun putLong(key: String, v: Long) = change { map[key] = v }
            override fun putFloat(key: String, v: Float) = change { map[key] = v }
            override fun putBoolean(key: String, v: Boolean) = change { map[key] = v }
            override fun remove(key: String) = change { map.remove(key) }
            override fun clear() = change { map.clear() }
            override fun commit(): Boolean { changes.forEach { it() }; return true }
            override fun apply() { commit() }
        }

        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }
}
