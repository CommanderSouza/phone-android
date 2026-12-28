// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossify.phone

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.provider.CallLog.Calls
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.children
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.bumptech.glide.Glide
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.request.RequestOptions
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.google.gson.Gson
import java.time.Duration
import local.phone.recording.RecorderSettingsActivity
import local.phone.recording.Recording
import local.phone.recording.RecordingsActivity
import org.fossify.commons.R as CommonsR
import org.fossify.commons.activities.ManageBlockedNumbersActivity
import org.fossify.commons.dialogs.CallConfirmationDialog
import org.fossify.commons.helpers.ContactsHelper
import org.fossify.commons.helpers.TAB_CALL_HISTORY
import org.fossify.commons.helpers.TAB_CONTACTS
import org.fossify.commons.helpers.TAB_FAVORITES
import org.fossify.commons.helpers.VIEW_TYPE_GRID
import org.fossify.commons.models.contacts.Contact
import org.fossify.phone.activities.CallActivity
import org.fossify.phone.activities.ConferenceActivity
import org.fossify.phone.activities.DialpadActivity
import org.fossify.phone.activities.MainActivity
import org.fossify.phone.activities.ManageSpeedDialActivity
import org.fossify.phone.activities.SettingsActivity
import org.fossify.phone.activities.SimpleActivity
import org.fossify.phone.adapters.RecentCallsAdapter
import org.fossify.phone.dialogs.ChangeSortingDialog
import org.fossify.phone.dialogs.ExportCallHistoryDialog
import org.fossify.phone.dialogs.FilterContactSourcesDialog
import org.fossify.phone.dialogs.ManageVisibleTabsDialog
import org.fossify.phone.dialogs.SelectContactDialog
import org.fossify.phone.dialogs.SelectSIMDialog
import org.fossify.phone.dialogs.ShowGroupedCallsDialog
import org.fossify.phone.extensions.config
import org.fossify.phone.helpers.CallManager
import org.fossify.phone.models.AudioRoute
import org.fossify.phone.models.CallLogItem
import org.fossify.phone.models.RecentCall
import org.fossify.phone.models.SpeedDial
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers

/**
 * All screens, dialogs and the states of the call page, drawn on the JVM in light and dark and with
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
            Manifest.permission.READ_PHONE_STATE, Manifest.permission.USE_FULL_SCREEN_INTENT,
        )
        SampleLook.use(context, corner)
        // Bitmaps in graphics memory do not exist here.
        Glide.init(context, GlideBuilder().setDefaultRequestOptions(RequestOptions().disallowHardwareConfig()))
        // Phone works only as the default phone app.
        val roles = context.getSystemService(android.app.role.RoleManager::class.java)
        shadowOf(roles).addAvailableRole(android.app.role.RoleManager.ROLE_DIALER)
        shadowOf(roles).addHeldRole(android.app.role.RoleManager.ROLE_DIALER)
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
    }

    private val started = mutableListOf<ActivityController<out Activity>>()

    private fun start(activity: Class<out Activity>, intent: Intent = Intent(context, activity)): Activity =
        Robolectric.buildActivity(activity, intent).also { started += it }.setup().get()

    /** A screen left open would lay its list out again during the next test, and fail there. */
    @After
    fun close() {
        started.forEach { it.close() }
        SampleOngoing.clear()
    }

    private fun settle() = repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(40) }

    private fun shoot(file: String, activity: Activity) {
        settle()
        // Lists filled after the first layout need one more pass.
        activity.window.decorView.requestLayout()
        settle()
        // The lists fade their rows in; a picture taken at once would show none.
        fun still(v: View) {
            v.clearAnimation()
            if (v is ViewGroup) {
                v.layoutAnimation = null
                for (i in 0 until v.childCount) still(v.getChildAt(i))
            }
        }
        still(activity.window.decorView)
        activity.window.decorView.captureRoboImage("src/test/screenshots/${file}_$name.png")
    }

    /** A menu, a dialog or a sheet lies in a window of its own, which only a picture of the whole screen has. */
    @OptIn(ExperimentalRoborazziApi::class)
    private fun shootScreen(file: String) {
        settle()
        captureScreenRoboImage("src/test/screenshots/${file}_$name.png")
    }

    private fun Activity.list(id: Int = R.id.fragment_list) = generateSequence(listOf(window.decorView as View)) { views ->
        views.flatMap { v -> (v as? ViewGroup)?.children?.toList().orEmpty() }.ifEmpty { null }
    }.flatten().filter { it.id == id && it.isShown }.first() as RecyclerView

    private fun RecyclerView.row(position: Int) = layoutManager!!.findViewByPosition(position)!!

    /** The main screen on [tab], with made-up people and calls. */
    private fun main(tab: Int): Activity {
        SamplePeople.use()
        SampleCalls.use()
        context.config.defaultTab = tab
        return start(MainActivity::class.java).also {
            settle()
            // It asks for full screen notifications, which Robolectric cannot allow.
            ShadowDialog.getLatestDialog()?.dismiss()
        }
    }

    private fun history() = main(TAB_CALL_HISTORY)

    private fun twoSims() {
        val telecom = context.getSystemService(TelecomManager::class.java)
        listOf("Work", "Home").forEachIndexed { i, label ->
            val account = PhoneAccount.builder(sim(i + 1), label).setAddress(Uri.fromParts("tel", "+553599000000${i + 1}", null))
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION).build().apply { ReflectionHelpers.callInstanceMethod<Unit>(this, "setIsEnabled", ReflectionHelpers.ClassParameter.from(Boolean::class.java, true)) }
            telecom.registerPhoneAccount(account)
        }
    }

    private fun sim(id: Int) = PhoneAccountHandle(ComponentName("com.android.phone", "Sims"), "sim$id")

    /** With no contacts the list shows its empty state. */
    @Test
    fun main() = shoot("main", start(MainActivity::class.java))

    @Test
    fun contacts() = shoot("contacts", main(TAB_CONTACTS))

    @Test
    fun favorites() = shoot("favorites", main(TAB_FAVORITES))

    @Test
    fun favoritesGrid() {
        context.config.viewType = VIEW_TYPE_GRID
        shoot("favorites_grid", main(TAB_FAVORITES))
    }

    @Test
    fun contactSelection() {
        val activity = main(TAB_CONTACTS)
        shoot("contacts", activity)
        activity.list().row(1).performLongClick()
        settle()
        activity.list().row(3).performClick()
        shoot("contact_selection", activity)
    }

    @Test
    fun search() {
        val activity = main(TAB_CONTACTS)
        activity.findViewById<EditText>(CommonsR.id.top_toolbar_search).apply { requestFocus(); setText("ma") }
        shoot("search", activity)
    }

    @Test
    fun menu() {
        val activity = main(TAB_CONTACTS)
        activity.findViewById<Toolbar>(CommonsR.id.top_toolbar).showOverflowMenu()
        shootScreen("menu")
    }

    /** The call history: its days are titles, and the calls of each are one group of cards. */
    @Test
    fun recents() {
        val activity = history()
        val adapter = activity.list(R.id.recents_list).adapter as RecentCallsAdapter
        val titles = (0 until adapter.itemCount).filter { adapter.isTitle(it) }
        assertEquals(adapter.currentList.indices.filter { adapter.currentList[it] is CallLogItem.Date }, titles)
        assertTrue(titles.size > 1 && titles.first() == 0)
        shoot("recents", activity)
    }

    @Test
    fun recentsTwoSims() {
        twoSims()
        shoot("recents_sims", history())
    }

    @Test
    fun recentsSelection() {
        val activity = history()
        shoot("recents", activity)
        activity.list(R.id.recents_list).row(1).performLongClick()
        settle()
        activity.list(R.id.recents_list).row(2).performClick()
        shoot("recents_selection", activity)
    }

    @Test
    fun recentsMenu() {
        val activity = history()
        shoot("recents", activity)
        activity.list(R.id.recents_list).row(2).findViewById<View>(R.id.overflow_menu_icon).performClick()
        shootScreen("recents_menu")
    }

    @Test
    fun recentsEmpty() {
        context.config.defaultTab = TAB_CALL_HISTORY
        shoot("recents_empty", start(MainActivity::class.java))
    }

    private fun dialpadWith(number: String): Activity {
        SamplePeople.use()
        return start(DialpadActivity::class.java).also {
            settle()
            it.findViewById<EditText>(R.id.dialpad_input).setText(number)
        }
    }

    @Test
    fun dialpad() = shoot("dialpad", dialpadWith("35991"))

    @Test
    fun dialpadNobody() = shoot("dialpad_nobody", dialpadWith("0800 555"))

    @Test
    fun dialpadHiddenNumbers() {
        context.config.hideDialpadNumbers = true
        shoot("dialpad_hidden_numbers", start(DialpadActivity::class.java))
    }

    @Test
    fun speedDial() {
        context.config.speedDial = Gson().toJson(listOf(SpeedDial(2, SamplePeople.number(0), "Ana Lima"), SpeedDial(5, SamplePeople.number(11), SamplePeople.NAMES[11])))
        shoot("speed_dial", start(ManageSpeedDialActivity::class.java))
    }

    @Test
    fun settings() = shoot("settings", start(SettingsActivity::class.java))

    @Test
    fun recordingSettings() = shoot("recording_settings", start(RecorderSettingsActivity::class.java))

    /** Compose draws no second frame after the first test here, so the screen opens again with its list loaded. */
    @Test
    fun blockedNumbers() {
        SamplePeople.use()
        val activity = start(ManageBlockedNumbersActivity::class.java)
        settle()
        activity.recreate()
        shootScreen("blocked_numbers")
    }

    @Test
    fun recordingsEmpty() = shoot("recordings_empty", start(RecordingsActivity::class.java))

    /** The list with its player, filled by hand: Android's store of recordings does not exist here. */
    @Test
    fun recordings() {
        val activity = start(RecordingsActivity::class.java) as RecordingsActivity
        settle()
        val now = System.currentTimeMillis()
        val list = listOf(
            Recording("content://a/1", "call.m4a", "Ana Lima", "+5535991230001", true, now - 3_600_000, 252_000), Recording("content://a/2", "call.m4a", "", "+5535991234567", false, now - 90_000_000, 61_000),
            Recording("content://a/3", "call.m4a", SamplePeople.NAMES[11], "+5535991230012", true, now - 190_000_000, 1_210_000),
        )
        ReflectionHelpers.setField(activity, "recordings", list)
        activity.findViewById<RecyclerView>(R.id.recordings_list).adapter!!.notifyDataSetChanged()
        activity.findViewById<View>(R.id.recordings_empty).visibility = View.GONE
        activity.findViewById<View>(R.id.player).visibility = View.VISIBLE
        activity.findViewById<TextView>(R.id.player_name).text = "Ana Lima"
        activity.findViewById<TextView>(R.id.player_time).text = "01:12 / 04:12"
        activity.findViewById<ImageView>(R.id.player_toggle).setImageResource(R.drawable.sym_pause)
        activity.findViewById<SeekBar>(R.id.player_position).apply { max = 252; progress = 72 }
        shoot("recordings", activity)
    }

    /** The call page with these calls. */
    private fun page(vararg calls: Call): Activity {
        SamplePeople.use()
        SampleOngoing.use(*calls)
        // As on a lock screen; an open one is told an error by Robolectric, which the page does not listen for.
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        // The arrows beside the handle move without end: frames come with the clock only, or the first one would never be over.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        return start(CallActivity::class.java).also { activity ->
            settle()
            ReflectionHelpers.setField(activity, "stopAnimation", true)
            settle()
            ShadowChoreographer.setPaused(false)
            // Drawn as at the start of their way.
            listOf(R.id.call_left_arrow, R.id.call_right_arrow).map { activity.findViewById<View>(it) }.forEach { arrow ->
                arrow.alpha = 1f; arrow.scaleX = 1f; arrow.scaleY = 1f; arrow.translationX = 0f
            }
        }
    }

    private val ana = SamplePeople.number(0)
    private val bruno = SamplePeople.number(1)

    private fun Activity.shown(id: Int) = findViewById<View>(id).isShown

    @Test
    fun callIncoming() {
        val activity = page(SampleOngoing.call(ana, Call.STATE_RINGING))
        assertTrue(activity.shown(R.id.call_draggable) && !activity.shown(R.id.call_end) && !activity.shown(R.id.ongoing_call_holder))
        shoot("call_incoming", activity)
    }

    @Test
    fun callIncomingButtons() {
        context.config.disableSwipeToAnswer = true
        twoSims()
        val activity = page(SampleOngoing.call("+5535991234567", Call.STATE_RINGING, account = sim(2)))
        assertTrue(activity.findViewById<View>(R.id.call_accept).hasOnClickListeners() && activity.findViewById<View>(R.id.call_decline).hasOnClickListeners())
        shoot("call_incoming_buttons", activity)
    }

    /** The handle on its way to an end: it takes that end's colour, and an accidental tap on an end does nothing. */
    @Test
    fun callSwipe() {
        val call = SampleOngoing.call(ana, Call.STATE_RINGING)
        val activity = page(call)
        val handle = activity.findViewById<View>(R.id.call_draggable)
        val accept = activity.findViewById<View>(R.id.call_accept)
        assertTrue(!accept.isClickable && !activity.findViewById<View>(R.id.call_decline).isClickable)
        fun touch(action: Int, x: Float) = MotionEvent.obtain(0, 0, action, x, 10f, 0).let { event ->
            // As if the finger were on the screen: the handle asks for the place on it.
            event.offsetLocation(-handle.x, 0f)
            handle.dispatchTouchEvent(event)
        }
        val start = handle.x + handle.width / 2f
        touch(MotionEvent.ACTION_DOWN, start)
        touch(MotionEvent.ACTION_MOVE, start + (accept.left - handle.left) / 2f)
        activity.window.decorView.captureRoboImage("src/test/screenshots/call_swipe_$name.png")
        assertTrue(handle.x > handle.left)
    }

    @Test
    fun callActive() {
        val activity = page(SampleOngoing.call(ana, Call.STATE_ACTIVE))
        CallManager.onAudioStateChanged(CallAudioState(false, CallAudioState.ROUTE_SPEAKER, CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_EARPIECE))
        activity.findViewById<View>(R.id.call_record).visibility = View.VISIBLE
        shoot("call_active", activity)
    }

    @Test
    fun callDialing() = shoot("call_dialing", page(SampleOngoing.call(SamplePeople.number(11), Call.STATE_DIALING)))

    @Test
    fun callHeld() {
        val activity = page(SampleOngoing.call(ana, Call.STATE_ACTIVE))
        activity.findViewById<View>(R.id.call_toggle_hold).performClick()
        activity.findViewById<View>(R.id.call_toggle_microphone).performClick()
        shoot("call_held", activity)
    }

    @Test
    fun callTwo() {
        val activity = page(SampleOngoing.call(bruno, Call.STATE_HOLDING), SampleOngoing.call(ana, Call.STATE_ACTIVE))
        assertTrue(activity.shown(R.id.call_swap) && activity.shown(R.id.call_merge) && !activity.shown(R.id.call_add))
        shoot("call_two", activity)
    }

    private fun conference() = listOf(SampleOngoing.call(ana, Call.STATE_ACTIVE), SampleOngoing.call(SamplePeople.number(11), Call.STATE_ACTIVE)).let {
        arrayOf(it[0], it[1], SampleOngoing.conference(*it.toTypedArray()))
    }

    @Test
    fun callConference() {
        val activity = page(*conference())
        assertTrue(activity.shown(R.id.call_manage))
        activity.findViewById<View>(R.id.call_record).visibility = View.VISIBLE
        activity.findViewById<TextView>(R.id.call_record_status).apply { visibility = View.VISIBLE; text = "Recording 00:12" }
        shoot("call_conference", activity)
    }

    @Test
    fun conferenceList() {
        SamplePeople.use()
        SampleOngoing.use(*conference())
        shoot("conference_list", start(ConferenceActivity::class.java))
    }

    @Test
    fun callKeypad() {
        val activity = page(SampleOngoing.call(ana, Call.STATE_ACTIVE))
        activity.findViewById<View>(R.id.call_dialpad).performClick()
        settle()
        activity.findViewById<EditText>(R.id.dialpad_input).setText("4021#")
        shoot("call_keypad", activity)
    }

    @Test
    fun callEnded() {
        val activity = page(SampleOngoing.call(ana, Call.STATE_ACTIVE))
        activity.findViewById<View>(R.id.call_end).performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        activity.window.decorView.captureRoboImage("src/test/screenshots/call_ended_$name.png")
    }

    @Test
    fun audioRoute() {
        val activity = page(SampleOngoing.call(ana, Call.STATE_ACTIVE))
        CallActivity::class.java.getDeclaredMethod("createOrUpdateAudioRouteChooser", Array<AudioRoute>::class.java, Boolean::class.java).apply { isAccessible = true }
            .invoke(activity, arrayOf(AudioRoute.SPEAKER, AudioRoute.EARPIECE, AudioRoute.BLUETOOTH), true)
        shootScreen("audio_route")
    }

    private fun dialog(file: String, activity: Activity = main(TAB_CONTACTS), show: (SimpleActivity) -> Unit) {
        show(activity as SimpleActivity)
        shootScreen("dialog_$file")
    }

    private fun recentCall(id: Int, minutesAgo: Int, type: Int, seconds: Int) = RecentCall(
        id, bruno, "Bruno Costa", "", System.currentTimeMillis() - minutesAgo * 60_000L, seconds, type, 1, bruno, if (id == 2) "Mobile" else "", false,
    )

    @Test
    fun dialogCallDetails() = dialog("call_details") {
        ShowGroupedCallsDialog(it, listOf(recentCall(1, 95, Calls.MISSED_TYPE, 0), recentCall(2, 130, Calls.OUTGOING_TYPE, 75), recentCall(3, 3000, Calls.INCOMING_TYPE, 4021)))
    }

    @Test
    fun dialogSim() {
        twoSims()
        dialog("sim") { SelectSIMDialog(it, ana) {} }
    }

    @Test
    fun dialogSort() = dialog("sort") { ChangeSortingDialog(it, true) {} }

    @Test
    fun dialogFilter() = dialog("filter") { FilterContactSourcesDialog(it) {} }

    @Test
    fun dialogTabs() = dialog("tabs") { ManageVisibleTabsDialog(it) }

    @Test
    fun dialogExport() = dialog("export") { ExportCallHistoryDialog(it) {} }

    /** Its button shakes without end, which would keep the clock of the test busy for ever. */
    @Test
    fun dialogConfirm() = dialog("confirm") {
        CallConfirmationDialog(it, "Ana Lima") {}
        ShadowDialog.getLatestDialog().findViewById<View>(CommonsR.id.call_confirm_phone).clearAnimation()
    }

    @Test
    fun dialogContact() = dialog("contact") { activity ->
        var people = emptyList<Contact>()
        ContactsHelper(activity).getContacts(showOnlyContactsWithNumbers = true) { people = it }
        settle()
        assertTrue(people.isNotEmpty())
        SelectContactDialog(activity, people) {}
    }

    @Test
    fun dialogFileName() = dialog("file_name", start(RecorderSettingsActivity::class.java)) {
        RecorderSettingsActivity::class.java.getDeclaredMethod("editFileName").apply { isAccessible = true }.invoke(it)
    }

    /** Android's largest text, with a long name. */
    @Test
    fun largeText() {
        RuntimeEnvironment.setFontScale(2f)
        SampleLook.use(context, corner)
        shoot("large_recents", history())
        shoot("large_contacts", main(TAB_CONTACTS))
        shoot("large_dialpad", dialpadWith("35991"))
        shoot("large_call", page(SampleOngoing.call(SamplePeople.number(11), Call.STATE_ACTIVE)))
        shoot("large_incoming", page(SampleOngoing.call(SamplePeople.number(11), Call.STATE_RINGING)))
    }

    /** A phone of 4 inches. */
    @Test
    fun smallScreen() {
        RuntimeEnvironment.setQualifiers("+w320dp-h480dp")
        SampleLook.use(context, corner)
        shoot("small_dialpad", dialpadWith("35991"))
        shoot("small_incoming", page(SampleOngoing.call(ana, Call.STATE_RINGING)))
        val activity = page(*conference())
        activity.findViewById<View>(R.id.call_record).visibility = View.VISIBLE
        activity.findViewById<TextView>(R.id.call_record_status).apply { visibility = View.VISIBLE; text = "Recording 00:12" }
        shoot("small_call", activity)
        activity.findViewById<View>(R.id.call_dialpad).performClick()
        shoot("small_keypad", activity)
        assertFalse(activity.shown(R.id.caller_name_label))
        activity.findViewById<View>(R.id.dialpad_close).performClick()
        settle()
        assertTrue(activity.shown(R.id.caller_name_label) && activity.shown(R.id.call_manage))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0} corner={1}")
        fun cases() = listOf(arrayOf<Any>(false, 0), arrayOf<Any>(false, 24), arrayOf<Any>(true, 0), arrayOf<Any>(true, 24))
    }
}
