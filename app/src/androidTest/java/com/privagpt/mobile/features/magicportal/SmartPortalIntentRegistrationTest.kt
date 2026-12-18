package com.privagpt.mobile.features.magicportal

import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmartPortalIntentRegistrationTest {
    private fun resolves(action: String, mime: String): Boolean {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(action).setType(mime).setPackage(app.packageName)
        return app.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .any { it.activityInfo.name == MagicPortalActivity::class.java.name && it.activityInfo.exported }
    }

    @Test fun deviceResolverFindsTextSelectionTextAndImageShare() {
        assertTrue(resolves(Intent.ACTION_PROCESS_TEXT, "text/plain"))
        assertTrue(resolves(Intent.ACTION_SEND, "text/plain"))
        assertTrue(resolves(Intent.ACTION_SEND, "image/png"))
        assertFalse(resolves(Intent.ACTION_SEND_MULTIPLE, "image/png"))
    }
}
