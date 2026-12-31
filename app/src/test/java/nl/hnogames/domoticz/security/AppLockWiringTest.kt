package nl.hnogames.domoticz.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class AppLockWiringTest {
    private val sources = File("src/main/java/nl/hnogames/domoticz")

    private fun source(path: String) = File(sources, path).readText()

    @Test
    fun theLockScreenIsNotExported() {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml")).getElementsByTagName("activity")
        val lock = (0 until nodes.length).map { nodes.item(it) as Element }
            .single { it.getAttribute("android:name") == "nl.hnogames.domoticz.security.LockActivity" }
        assertEquals("false", lock.getAttribute("android:exported"))
        assertEquals("singleTop", lock.getAttribute("android:launchMode"))
    }

    @Test
    fun aWrongCodeIsToldInTheDialog() {
        val lock = source("security/LockActivity.kt")
        assertTrue("askPassword(true)" in lock)
        assertTrue("val code = if (wrong) getString(R.string.security_wrong_code) else null" in lock)
        assertTrue("dialog.show(passwordMessage(wrong, tries.waitMs()))" in lock)
    }

    @Test
    fun wrongPasswordsAreCountedAndAnUnlockStartsAnew() {
        val lock = source("security/LockActivity.kt")
        // nothing is looked at during a wait
        assertTrue("tries.attempt(password) { serverPasswords().accepts(it) }" in lock)
        // OK and Done are off during a wait, and a second tap on OK is not a second try
        assertTrue("dialog.show(passwordMessage(wrong, tries.waitMs())) { tries.waitMs() <= 0 }" in lock)
        assertTrue(Regex("if \\(taken\\) return\\s+taken = true\\s").containsMatchIn(lock))
        assertTrue("ready," in source("ui/PasswordDialog.java"))
        assertTrue("tries.reset()" in lock.substringAfter("private fun unlock() {").substringBefore("}"))
    }

    @Test
    fun aDamagedServerListIsToldToTheLock() {
        val lock = source("security/LockActivity.kt").substringAfter("private fun serverPasswords(): LockPasswords {")
        assertTrue("damaged = { servers.isServerListDamaged }," in lock.substringBefore("private fun render("))
        // a login which could not be read is tried again
        assertTrue("openActiveLogin()" in lock.substringBefore("private fun render("))
    }

    @Test
    fun theCountOfWrongPasswordsStaysOnThisPhone() {
        val rules = File("src/main/res/xml/data_extraction_rules.xml").readText()
        val excluded = "<exclude domain=\"sharedpref\" path=\"app_lock_tries.xml\" />"
        assertTrue(excluded in rules.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>"))
        assertTrue(excluded in rules.substringAfter("<device-transfer>").substringBefore("</device-transfer>"))
    }

    @Test
    fun theLockUsesAClockWhichRunsInSleepAndStartsLocked() {
        val lock = source("security/AppLock.kt")
        assertTrue("AppLockState(SystemClock::elapsedRealtime) { settings?.isStartupSecurityEnabled ?: true }" in lock)
    }

    @Test
    fun theLockIsSetUpBeforeTheTrackerFeedsIt() {
        val app = source("app/AppController.java")
        val init = app.indexOf("AppLock.init(this, mSharedPrefs);")
        assertTrue(init >= 0 && init < app.indexOf("registerActivityLifecycleCallbacks(new AppLifecycleTracker());"))
    }

    @Test
    fun theTrackerTellsTheLockAboutEveryActivity() {
        val tracker = source("app/AppController.java").substringAfter("class AppLifecycleTracker")
        listOf("Created", "Started", "Stopped", "Resumed", "Destroyed").forEach {
            val body = tracker.substringAfter("void onActivity$it(").substringBefore("@Override")
            // the lock has its own exempt screens: nothing returns before it is told
            assertTrue(it, "AppLock.${it.lowercase()}(activity);" in body.substringBefore("return;"))
        }
    }

    @Test
    fun theScreenGoingOffIsHeardByNoOtherAppsReceiver() {
        val lock = source("security/AppLock.kt")
        assertTrue("if (intent.action == Intent.ACTION_SCREEN_OFF) screenOff()" in lock)
        assertTrue("IntentFilter\\(Intent\\.ACTION_SCREEN_OFF\\),\\s+ContextCompat\\.RECEIVER_NOT_EXPORTED".toRegex()
            .containsMatchIn(lock.replace("\r", "")))
    }

    @Test
    fun backNeverClosesTheLockScreen() {
        val lock = source("security/LockActivity.kt")
        assertTrue("addCallback(this) { LockRules.back({ moveTaskToBack(true) }, ::goHome) }" in lock)
    }

    @Test
    fun aScreenIsCoveredWhenItStartsAndWhenItResumes() {
        val lock = source("security/AppLock.kt").replace("\r", "")
        listOf("started", "resumed").forEach {
            val body = lock.substringAfter("fun $it(activity: Activity) {").substringBefore("\n    }")
            assertTrue(it, body.indexOf("state.$it(") >= 0 && body.indexOf("state.$it(") < body.indexOf("cover(activity)"))
        }
        // a late event of the screen going off covers what is in view
        assertTrue(Regex("state\\.screenOff\\(\\)\\s+inView\\.toList\\(\\)\\.forEach\\(::cover\\)").containsMatchIn(lock))
        val cover = lock.substringAfter("private fun cover(activity: Activity) {").substringBefore("private fun reveal(")
        assertTrue("if (LockScope.of(activity.javaClass) != LockScope.COVERED) return" in cover)
        assertTrue("if (!state.isLocked()) return reveal(activity)" in cover)
        // hidden before the lock screen is asked for, which may fail
        assertTrue(cover.indexOf("View.INVISIBLE") in 0 until cover.indexOf("startActivity("))
        assertTrue("Intent(activity, LockActivity::class.java)" in cover)
        assertTrue("FLAG_ACTIVITY_NEW_TASK" !in cover)
        val unlocked = lock.substringAfter("fun unlocked() {").substringBefore("\n    }")
        assertTrue("hidden.toList().forEach(::reveal)" in unlocked)
        // every lock screen closes with it
        assertTrue("covers.toList().forEach { it.finish() }" in unlocked)
    }

    @Test
    fun everyScreenIsKeptOutOfRecentsWhileTheLockIsOn() {
        val lock = source("security/AppLock.kt").replace("\r", "")
        listOf("created", "started", "resumed").forEach {
            val body = lock.substringAfter("fun $it(activity: Activity) {").substringBefore("\n    }")
            // no scope is looked at: the lock screen and the exempt ones too
            assertTrue(it, "\n        hideInRecents(activity)\n" in body)
        }
        assertTrue("RecentsPrivacy.apply(activity, settings?.isStartupSecurityEnabled == true)" in lock)
        // switched on or off while screens are open
        assertTrue("settingListener = preferences.onStartupSecurityChanged { settingChanged() }" in lock)
        assertTrue("fun settingChanged() = made.toList().forEach(::hideInRecents)" in lock)
        assertTrue("made.add(activity)" in lock)
        assertTrue(Regex("if \\(key == null \\|\\| PREF_STARTUP_PROTECTION_ENABLED\\.equals\\(key\\)\\)\\s+changed\\.run\\(\\);")
            .containsMatchIn(source("utils/SharedPrefUtil.java")))
    }

    @Test
    fun thereIsNoSecondLock() {
        val files = sources.walk().filter { it.isFile }.toList()
        val prompting = files.filter { "BiometricPrompt" in it.readText() && it.parentFile.name != "security" }
        assertEquals(emptyList<String>(), prompting.map { it.name })
        listOf(
            "InitBiometric", "FallbackSecurity", "authenticateUser", "authPromptRequested", "fromSettings",
            "setAuthPending", "getAuthPending", "SignIn.lock(",
        ).forEach { name -> assertEquals(name, emptyList<String>(), files.filter { name in it.readText() }.map { it.name }) }
        assertTrue(Regex("public boolean isAppLocked\\(\\) \\{\\s+return AppLock\\.isLocked\\(this\\);")
            .containsMatchIn(source("MainActivity.java")))
    }

    /** A picked file can come back after the app locked. */
    @Test
    fun whoReadsAPickedFileWaitsForTheUnlock() {
        listOf("SettingsActivity.java", "FirebaseSettingsActivity.java", "ui/onboarding/OnboardingFragment.kt").forEach {
            val text = source(it).replace("\r", "")
            assertTrue(it, "held.release(AppLock.isLocked(" in text)
            // on the return after the unlock, and kept over a new process
            val resume = text.substringAfter("onResume()").substringAfter("{").substringBefore("\n    }")
            assertTrue(it, "releaseHeld()" in resume)
            assertTrue(it, "held.uri" in text || "held.getUri()" in text)
            assertTrue(it, "HeldResult(" in text.substringAfter("savedInstanceState"))
        }
        // nothing else runs what was picked
        val settings = source("SettingsActivity.java")
        assertEquals(1, Regex("onFilePicked\\(code,").findAll(settings).count())
        assertEquals(2, Regex("onFilePicked\\(").findAll(settings).count())
        assertEquals(2, Regex("parseGoogleServicesJson\\(").findAll(source("FirebaseSettingsActivity.java")).count())
        assertEquals(2, Regex("\\brestore\\(").findAll(source("ui/onboarding/OnboardingFragment.kt")).count())
    }

    @Test
    fun theHealthPermissionIsAnnouncedAsATrip() {
        assertTrue(Regex("it\\.launch\\(asked\\)[\\s\\S]{0,200}?AppLock\\.tripStarted\\(\\)")
            .containsMatchIn(source("ui/sensors/SensorAccess.kt")))
        // and ends with the answer, which can come without a screen
        assertTrue(Regex("fun healthAnswered\\(granted: Set<String>\\) \\{[^}]*?AppLock\\.tripAnswered\\(\\)")
            .containsMatchIn(source("ui/sensors/SensorAccess.kt")))
    }

    @Test
    fun theSignInCodeIsNotAskedBehindTheLock() {
        val signIn = source("ui/signin/SignIn.kt")
        assertTrue("AppController.isAppInForeground() && AppLock.isLocked(context)" in signIn)
        assertTrue("activity != null, claim, locked(app))" in signIn)
        assertTrue("if (AppLock.isLocked(activity)) return" in signIn)
    }

    /**
     * Who starts something for a result, and the activity that hosts it. A new caller belongs here, on an activity
     * with the trip hook: otherwise the app locks while the user is in a picker.
     */
    private val forResult = mapOf(
        "MainActivity.java" to "MainActivity.java",
        "FirebaseSettingsActivity.java" to "FirebaseSettingsActivity.java",
        "SettingsActivity.java" to "SettingsActivity.java",
        "fragments/Camera.java" to "CameraActivity.java",
        "ui/onboarding/OnboardingFragment.kt" to "onboarding/OnboardingActivity.java",
        "ui/routines/AddStarterFlowFragment.kt" to "ui/routines/RoutinesActivity.kt",
        // opens the settings of the system, from whatever screen asks for a permission
        "permissions/PermissionManager.kt" to "onboarding/OnboardingActivity.java",
        // the contract of Health Connect's permission sheet, which the sensor pages launch
        "sensors/source/HealthSource.kt" to "ui/sensors/SensorsActivity.kt",
    )

    @Test
    fun everyCallerForAResultIsKnown() {
        val calls = Regex(
            "\\bstartActivityForResult\\(|ActivityResultContracts\\.(StartActivityForResult|" +
                "Open\\w*Document|CreateDocument|Get\\w*Content|TakePicture|PickContact|Pick\\w*VisualMedia|CaptureVideo)|" +
                // a contract of our own
                "\\bActivityResultContract\\b",
        )
        val found = sources.walk().filter { it.isFile && calls.containsMatchIn(it.readText()) }
            .map { it.relativeTo(sources).invariantSeparatorsPath }
            .filter { it != "app/AppCompatAssistActivity.java" }
            .toSortedSet()
        // OnboardingActivity is found for its own override
        assertEquals((forResult.keys + "onboarding/OnboardingActivity.java").toSortedSet(), found)
    }

    /** The hook does not see a start for an IntentSender: a listed host would pass wrongly. */
    @Test
    fun nothingStartsAnIntentSenderForAResult() {
        val used = sources.walk().filter { it.isFile && "IntentSenderForResult" in it.readText() }.map { it.name }.toList()
        assertEquals(emptyList<String>(), used)
    }

    @Test
    fun everyHostTellsTheLock() {
        val hook = "AppLock.startingForResult(this, intent, requestCode);"
        assertTrue(hook in source("app/AppCompatAssistActivity.java"))
        forResult.values.toSet().forEach { host ->
            val text = source(host)
            assertTrue(
                host,
                hook in text || "extends AppCompatAssistActivity" in text || ": AppCompatAssistActivity()" in text,
            )
            // a start which failed is no trip
            if (hook in text) assertTrue(host, text.indexOf("super.startActivityForResult") < text.indexOf(hook))
        }
    }
}
