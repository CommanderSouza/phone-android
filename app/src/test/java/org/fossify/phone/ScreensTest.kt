// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossify.phone

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import local.phone.recording.RecorderSettingsActivity
import local.phone.recording.RecordingsActivity
import org.fossify.phone.activities.DialpadActivity
import org.fossify.phone.activities.MainActivity
import org.fossify.phone.activities.SettingsActivity
import org.fossify.phone.extensions.config
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The main screen and the settings, drawn on the JVM in light and dark and with
 * Escale's square and round corners. `gradle :app:recordRoborazziDebug` redraws src/test/screenshots.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
class ScreensTest(private val dark: Boolean, private val corner: Int) {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val name = (if (dark) "dark" else "light") + "_r$corner"

    @Before
    fun setUp() {
        if (dark) RuntimeEnvironment.setQualifiers("+night")
        shadowOf(context as Application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG, Manifest.permission.CALL_PHONE, Manifest.permission.POST_NOTIFICATIONS,
        )
        SampleLook.use(context, corner)
        // Phone works only as the default phone app.
        val roles = context.getSystemService(android.app.role.RoleManager::class.java)
        shadowOf(roles).addAvailableRole(android.app.role.RoleManager.ROLE_DIALER)
        shadowOf(roles).addHeldRole(android.app.role.RoleManager.ROLE_DIALER)
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
    }

    private fun settle() = repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); Thread.sleep(60) }

    private fun shoot(file: String, activity: Activity) {
        settle()
        // Lists filled after the first layout need one more pass.
        activity.window.decorView.requestLayout()
        settle()
        // The lists fade their rows in; a picture taken at once would show none.
        fun still(v: android.view.View) {
            v.clearAnimation()
            if (v is android.view.ViewGroup) {
                v.layoutAnimation = null
                for (i in 0 until v.childCount) still(v.getChildAt(i))
            }
        }
        still(activity.window.decorView)
        activity.window.decorView.captureRoboImage("src/test/screenshots/${file}_$name.png")
    }

    @Test
    fun main() = shoot("main", Robolectric.buildActivity(MainActivity::class.java).setup().get())

    /** The call history, with made-up calls. */
    @Test
    fun recents() {
        SampleCalls.use()
        shoot("recents", history())
    }

    @Test
    fun recentsEmpty() = shoot("recents_empty", history())

    private fun history(): Activity {
        context.config.defaultTab = org.fossify.commons.helpers.TAB_CALL_HISTORY
        return Robolectric.buildActivity(MainActivity::class.java).setup().get()
    }

    @Test
    fun dialpad() {
        val activity = Robolectric.buildActivity(DialpadActivity::class.java).setup().get()
        activity.findViewById<android.widget.EditText>(R.id.dialpad_input).setText("35991")
        shoot("dialpad", activity)
    }

    @Test
    fun settings() = shoot("settings", Robolectric.buildActivity(SettingsActivity::class.java).setup().get())

    @Test
    fun recordingSettings() = shoot("recording_settings", Robolectric.buildActivity(RecorderSettingsActivity::class.java).setup().get())

    @Test
    fun recordings() = shoot("recordings", Robolectric.buildActivity(RecordingsActivity::class.java).setup().get())

    /** The layout during a call: without one the activity closes itself. */
    @Test
    fun call() {
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        activity.setContentView(R.layout.activity_call)
        for (id in listOf(R.id.ongoing_call_holder, R.id.controls_single_call, R.id.call_end, R.id.call_record, R.id.call_record_status)) {
            activity.findViewById<android.view.View>(id).visibility = android.view.View.VISIBLE
        }
        for ((id, text) in listOf(R.id.call_record_status to "Recording 00:12", R.id.caller_name_label to "Ana Lima", R.id.caller_number to "+55 35 90000-0000", R.id.call_status_label to "01:24")) {
            activity.findViewById<android.widget.TextView>(id).text = text
        }
        shoot("call", activity)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0} corner={1}")
        fun cases() = listOf(arrayOf<Any>(false, 0), arrayOf<Any>(false, 24), arrayOf<Any>(true, 0), arrayOf<Any>(true, 24))
    }
}
