package nl.hnogames.domoticz.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What needs Android to run, so the source is looked at. */
class LoginMigrationWiringTest {
    private fun source(path: String) = File("src/main/java/nl/hnogames/domoticz", path).readText()

    @Test fun theStoredPasswordsAreSealedAtEveryStart() {
        val start = source("app/AppController.java").substringAfter("public void onCreate()")
            .substringBefore("public void HandleSubscriptions()")
        assertTrue("LoginMigration.runLater(" in start)
    }

    @Test fun whatAnImportBringsIsSealedToo() {
        val import = source("utils/SharedPrefUtil.java").substringAfter("boolean loadSharedPreferencesFromFile(")
            .substringAfter("if (res) {")
        assertTrue("LoginMigration.runLater(prefs, mContext.getNoBackupFilesDir());" in import)
    }

    /** The lock of the stored servers holds within one process only. */
    @Test fun everythingRunsInOneProcess() {
        val manifests = File("src").walk().filter { it.name == "AndroidManifest.xml" }.toList()
        assertTrue(manifests.isNotEmpty())
        for (manifest in manifests) assertFalse(manifest.path, "android:process" in manifest.readText())
    }
}
