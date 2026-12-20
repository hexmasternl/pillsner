package nl.hexmaster.pillsner.ui

import android.Manifest
import android.os.Build
import androidx.test.rule.GrantPermissionRule

/**
 * Grants the notification permission before the test's activity starts.
 *
 * Any test that shows the whole app reaches Home, and Home asks for this permission once. On
 * Android 13 and later the system dialog then covers the app a moment later, and every gesture
 * after that fails with "No compose hierarchies found", or waits for a window that never gets
 * focus. Whether a test is caught depends only on how fast the device is. Granting the permission
 * up front keeps such tests about what they test. Use it as the first rule (`order = 0`), so it
 * runs before the compose rule launches the activity.
 */
fun notificationPermissionGranted(): GrantPermissionRule =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        GrantPermissionRule.grant()
    }
