// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.os.SystemClock
import android.telecom.Call
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.core.net.toUri
import local.phone.recording.plan.CapturePlan
import local.phone.recording.plan.RecordingFailure
import local.phone.recording.plan.RecordingPlan
import org.fossify.phone.R
import org.fossify.phone.extensions.getStateCompat
import org.fossify.phone.extensions.isConference
import org.fossify.phone.extensions.isOutgoing
import org.fossify.phone.helpers.CallManager
import org.fossify.phone.helpers.CallManagerListener
import org.fossify.phone.helpers.CallNotificationManager
import org.fossify.phone.models.AudioRoute
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.TimeoutException

/**
 * Records one call at a time, when asked or by the rules, for as long as that call lasts. The sound is captured and
 * written by a process that Shizuku runs ([local.phone.recording.shell.RecorderService]); this side decides when, and
 * lives as long as the call does, as Android itself keeps the phone app going then.
 *
 * Its state belongs to the main thread; Shizuku, the contacts and the files are only touched on [worker].
 */
@SuppressLint("StaticFieldLeak") // It is the application's context.
object CallRecorder : CallManagerListener {
    private const val VOIP_TIMEOUT_MS = 500L
    private const val FILE_TIMEOUT_MS = 3_000L
    private const val POLL_MS = 50L

    private lateinit var context: Context
    private lateinit var shizuku: ShizukuLink
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    var state: RecorderState = RecorderState.Idle
        private set

    /** Called on the main thread with every change of [state]. */
    val listeners = CopyOnWriteArraySet<() -> Unit>()

    /** The recording being made, once its file exists. */
    var current: Recording? = null
        private set

    /** The call being recorded. */
    private var call: Call? = null

    /** Who takes part in it, if it is a conference: when it ends with one of them left, that call goes on. */
    private var members = emptySet<Call>()

    /** Calls the rules have had their say about, or the user. */
    private val decided: MutableSet<Call> = Collections.newSetFromMap(WeakHashMap())

    /** Tells a failure of this recording from a late one of the last. */
    private var session = 0

    fun follow(app: Context) {
        context = app.applicationContext
        shizuku = ShizukuLink(context) { main.post { handle(RecorderEvent.Failed(RecorderProblem.ShizukuStopped)) } }
        CallManager.addListener(this)
    }

    /** Whether there is a recording to stop, or a call to record. */
    val isAvailable get() = state != RecorderState.Idle || CallManager.getState() == Call.STATE_ACTIVE

    fun toggle() {
        when (state) {
            RecorderState.Idle -> CallManager.getPrimaryCall()?.takeIf { it.getStateCompat() == Call.STATE_ACTIVE }?.let(::start)
            is RecorderState.Starting, is RecorderState.Recording -> handle(RecorderEvent.Stop)
            RecorderState.Stopping -> Unit
        }
    }

    override fun onStateChanged() = sync()

    override fun onPrimaryCallChanged(call: Call) = sync()

    override fun onAudioStateChanged(audioState: AudioRoute) = Unit

    private fun sync() {
        followCall()
        if (state != RecorderState.Idle) return
        val primary = CallManager.getPrimaryCall()
        if (primary == null) {
            worker.execute { shizuku.close() }
            return
        }
        when (primary.getStateCompat()) {
            Call.STATE_ACTIVE -> if (decided.add(primary) && !primary.isConference()) startIfWanted(primary)
            // Shizuku takes a second to start the recorder: it can do so while the phone rings.
            Call.STATE_RINGING, Call.STATE_DIALING ->
                if (RecorderSettings(context).rules().of(!primary.isOutgoing()).on) {
                    worker.execute { if (shizuku.awaitReady() == null) runCatching { shizuku.connect() } }
                }
        }
    }

    /** What happens to the recorded call happens to its recording. */
    private fun followCall() {
        var recorded = call ?: return
        recorded.parent?.let {
            recorded = it
            decided += it
        }
        if (recorded.isConference()) members = recorded.children.toSet()
        if (recorded.getStateCompat() == Call.STATE_DISCONNECTED) {
            val left = members.firstOrNull { it.parent == null && it.getStateCompat() in listOf(Call.STATE_ACTIVE, Call.STATE_HOLDING) }
            if (left != null) recorded = left
            members = emptySet()
        }
        call = recorded
        when (recorded.getStateCompat()) {
            Call.STATE_ACTIVE -> handle(RecorderEvent.CallActive)
            Call.STATE_HOLDING -> handle(RecorderEvent.CallHeld)
            Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> handle(RecorderEvent.CallEnded)
        }
    }

    private fun startIfWanted(wanted: Call) {
        val rules = RecorderSettings(context).rules()
        val incoming = !wanted.isOutgoing()
        if (!rules.of(incoming).on) return
        val number = wanted.number()
        worker.execute {
            val book = ContactBook(context)
            val ids = book.find(number).ids
            val chosen = rules.of(incoming).takeIf { it.usesChosen }?.chosen.orEmpty().any { book.idOf(it) in ids }
            if (rules.wants(incoming, number, isContact = ids.isNotEmpty(), isChosen = chosen)) {
                main.post { if (state == RecorderState.Idle && wanted.getStateCompat() == Call.STATE_ACTIVE) start(wanted) }
            }
        }
    }

    private fun start(target: Call) {
        call = target
        members = emptySet()
        decided += target
        handle(RecorderEvent.Start)
        // It may have been put on hold or ended since.
        followCall()
    }

    private fun handle(event: RecorderEvent) {
        val step = state.on(event, SystemClock.elapsedRealtime())
        val changed = step.state != state
        state = step.state
        step.effects.forEach(::perform)
        if (!changed) return
        listeners.forEach { it() }
        if (CallManager.getState() in listOf(Call.STATE_ACTIVE, Call.STATE_HOLDING)) CallNotificationManager(context).setupNotification()
        if (state == RecorderState.Idle) {
            call = null
            // The next call may have been waiting for its turn.
            sync()
        }
    }

    private fun perform(effect: RecorderEffect) {
        when (effect) {
            RecorderEffect.StartEngine -> startEngine()
            is RecorderEffect.StopEngine -> stopEngine(effect.discard)
            RecorderEffect.Pause -> worker.execute { tell { pauseRecording() } }
            RecorderEffect.Resume -> worker.execute { tell { resumeRecording() } }
            is RecorderEffect.Report -> RecorderNotice.show(context, effect.problem)
        }
    }

    private class Trouble(val problem: RecorderProblem, cause: Throwable? = null) : Exception(cause)

    private fun startEngine() {
        val target = call ?: return
        val number = target.number()
        val incoming = !target.isOutgoing()
        val conference = target.isConference()
        val wifi = target.details.hasProperty(Call.Details.PROPERTY_WIFI)
        val own = ++session
        val callback = object : IRecorderCallback.Stub() {
            override fun onRecordingFailure(error: RecordingFailure) {
                val problem = when (error) {
                    RecordingFailure.CAPTURE_IS_SILENT -> RecorderProblem.NoSound
                    RecordingFailure.CAPTURE_START_FAILED -> RecorderProblem.NoStart
                    RecordingFailure.CAPTURE_READ_FAILED -> RecorderProblem.ReadFailed
                }
                main.post { if (own == session) handle(RecorderEvent.Failed(problem)) }
            }
        }
        worker.execute {
            try {
                val recorder = connect()
                val caller = if (conference) context.getString(R.string.conference) else ContactBook(context).find(number).name
                val recording = begin(recorder, caller, number, incoming, plan(wifi), callback)
                main.post {
                    current = recording
                    handle(RecorderEvent.Started)
                }
            } catch (e: Trouble) {
                RecorderLog.e("No recording: ${e.problem}", e.cause)
                main.post { handle(RecorderEvent.StartFailed(e.problem)) }
            }
        }
    }

    private fun connect(): IRecorderService {
        shizuku.awaitReady()?.let { throw Trouble(it) }
        return try {
            shizuku.connect()
        } catch (e: TimeoutException) {
            throw Trouble(RecorderProblem.NoAnswer, e)
        } catch (e: RuntimeException) { // Shizuku's own, when it goes away meanwhile.
            throw Trouble(RecorderProblem.NoAnswer, e)
        }
    }

    private fun begin(
        recorder: IRecorderService, caller: String, number: String, incoming: Boolean, plan: RecordingPlan, callback: IRecorderCallback,
    ): Recording {
        val store = RecordingStore(context)
        val now = System.currentTimeMillis()
        val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())
        val file = FileNames.format(RecorderSettings(context).fileName, at, caller, number, incoming)
        val uri = try {
            store.create(file, plan.codec.containerExtension)
        } catch (e: Exception) { // A picked folder's app may send anything over.
            throw Trouble(RecorderProblem.NoFolder, e)
        }
        try {
            store.open(uri).use { recorder.startRecording(it, plan, callback) }
        } catch (e: Exception) {
            store.delete(uri)
            throw Trouble(if (e is RemoteException) RecorderProblem.NoAnswer else RecorderProblem.NoStart, e)
        }
        return Recording(uri.toString(), file + plan.codec.containerExtension, caller, number, incoming, now).also(store::note)
    }

    private fun plan(wifi: Boolean): RecordingPlan {
        val settings = RecorderSettings(context)
        val voip = CapturePlan.AudioPlayback.isSupportedForAndroidVersion() && isVoip(wifi)
        return settings.source.plan(settings.codec, settings.codec.bitRates[settings.quality], settings.split, voip)
    }

    /**
     * Whether the call takes the audio path of internet calls, as Wi-Fi calls do on some phones. Those can be slow to
     * switch to it (ShizuCallRecorder issue 136), so for them it is asked more than once.
     */
    private fun isVoip(wifi: Boolean): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        val end = SystemClock.elapsedRealtime() + if (wifi) VOIP_TIMEOUT_MS else 0
        while (true) {
            if (audio.mode == AudioManager.MODE_IN_COMMUNICATION || audio.mode == AudioManager.MODE_COMMUNICATION_REDIRECT) return true
            if (SystemClock.elapsedRealtime() >= end) return false
            Thread.sleep(POLL_MS)
        }
    }

    private fun stopEngine(discard: Boolean) {
        val recording = current
        current = null
        worker.execute {
            // It answers when the file is finished.
            tell { stopRecording() }
            if (recording != null) finish(recording, discard)
            main.post { handle(RecorderEvent.Stopped) }
        }
    }

    private fun finish(recording: Recording, discard: Boolean) {
        val store = RecordingStore(context)
        val uri = recording.uri.toUri()
        if (discard) {
            store.delete(uri)
            return
        }
        val length = length(store, uri)
        store.note(recording.copy(length = length))
        store.finished(uri)
        main.post {
            if (length > 0) {
                Toast.makeText(context, R.string.recording_saved, Toast.LENGTH_SHORT).show()
            } else {
                RecorderNotice.show(context, RecorderProblem.Damaged)
            }
        }
    }

    /** When Shizuku stops, the recorder finishes the file on its own, and that takes a moment. */
    private fun length(store: RecordingStore, uri: Uri): Long {
        val end = SystemClock.elapsedRealtime() + FILE_TIMEOUT_MS
        while (true) {
            val length = store.length(uri)
            if (length > 0 || SystemClock.elapsedRealtime() >= end) return length
            Thread.sleep(POLL_MS * 10)
        }
    }

    /** A recorder that is gone has nothing left to be told. */
    private fun tell(action: IRecorderService.() -> Unit) {
        try {
            shizuku.running()?.action()
        } catch (e: Exception) { // RemoteException, or what the recorder threw.
            RecorderLog.w("The recorder did not answer", e)
        }
    }

    /** Empty when the caller hides it. */
    private fun Call.number(): String =
        if (details.handlePresentation == TelecomManager.PRESENTATION_ALLOWED) details.handle?.schemeSpecificPart.orEmpty() else ""
}
