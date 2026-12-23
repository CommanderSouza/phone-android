// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.content.ClipData
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.text.format.DateUtils
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.extensions.getFormattedDuration
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.phone.R
import org.fossify.phone.activities.SimpleActivity
import org.fossify.phone.databinding.ActivityRecordingsBinding
import org.fossify.phone.databinding.ItemRecordingBinding

/** The recorded calls: play, share, delete. */
class RecordingsActivity : SimpleActivity() {
    private val binding by viewBinding(ActivityRecordingsBinding::inflate)
    private val store by lazy { RecordingStore(applicationContext) }
    private val adapter = Adapter()
    private var recordings = emptyList<Recording>()
    private val playback: RecordingPlayer by lazy { RecordingPlayer(this, ::showPlayer) { toast(R.string.recording_not_playable) } }

    /** Of the last [load], so that an older one stops. */
    private var loading = 0

    private val recorderChanged: () -> Unit = ::load

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomSystem = listOf(binding.recordingsHolder))
        setupMaterialScrollListener(binding.recordingsList, binding.recordingsAppbar)
        updateTextColors(binding.recordingsHolder)
        binding.recordingsList.adapter = adapter
        val symbol = getDrawable(R.drawable.sym_radio_button_checked)!!.mutate()
        val size = resources.getDimensionPixelSize(R.dimen.recordings_empty_symbol)
        symbol.setBounds(0, 0, size, size)
        symbol.setTint(getColor(R.color.escale_on_surface_variant))
        binding.recordingsEmpty.setCompoundDrawablesRelative(null, symbol, null, null)
        binding.playerToggle.setOnClickListener { playback.toggle() }
        binding.playerPosition.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) playback.seek(progress)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit

            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }

    override fun onStart() {
        super.onStart()
        CallRecorder.listeners += recorderChanged
        load()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.recordingsAppbar, NavigationIcon.Arrow)
    }

    override fun onStop() {
        super.onStop()
        CallRecorder.listeners -= recorderChanged
        loading++
        playback.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        playback.close()
    }

    private fun load() {
        val turn = ++loading
        ensureBackgroundThread {
            var list = store.list()
            show(list, turn)
            // Files from elsewhere, or of a recording that outlived the app: their length and caller are looked up once.
            for (recording in list.filter { it.length == 0L }) {
                if (turn != loading) return@ensureBackgroundThread
                if (recording.uri == CallRecorder.current?.uri) continue
                val measured = recording.copy(
                    length = store.length(recording.uri.toUri()),
                    name = recording.name.ifEmpty { ContactBook(this).find(recording.number).name }
                )
                if (measured.length == 0L) continue
                store.note(measured)
                list = list.map { if (it.uri == measured.uri) measured else it }
            }
            show(list, turn)
        }
    }

    private fun show(list: List<Recording>, turn: Int) = runOnUiThread {
        if (turn != loading) return@runOnUiThread
        // The one being made is not a file to play yet.
        recordings = list.filter { it.uri != CallRecorder.current?.uri }
        adapter.notifyDataSetChanged()
        binding.recordingsEmpty.isVisible = recordings.isEmpty()
    }

    private fun showPlayer() = with(binding) {
        val recording = playback.recording
        player.isVisible = recording != null
        if (recording == null) return@with
        playerName.text = title(recording)
        playerToggle.setImageResource(if (playback.isPlaying) R.drawable.sym_pause else R.drawable.sym_play_arrow)
        playerToggle.contentDescription = getString(if (playback.isPlaying) R.string.recording_pause else R.string.recording_play)
        playerPosition.max = playback.length
        playerPosition.progress = playback.position
        playerTime.text = "${duration(playback.position.toLong())} / ${duration(playback.length.toLong())}"
    }

    private fun title(recording: Recording) = recording.name.ifEmpty { recording.number }.ifEmpty { getString(R.string.unknown_caller) }

    private fun duration(milliseconds: Long) = (milliseconds / 1000).toInt().getFormattedDuration()

    private fun share(recording: Recording) {
        val uri = recording.uri.toUri()
        val send = Intent(Intent.ACTION_SEND).apply {
            type = contentResolver.getType(uri) ?: "audio/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, null))
    }

    private fun delete(recording: Recording) {
        ConfirmationDialog(this, messageId = R.string.recording_delete_question, positive = R.string.delete, negative = R.string.cancel) {
            if (playback.recording?.uri == recording.uri) playback.close()
            ensureBackgroundThread {
                val deleted = store.delete(recording.uri.toUri())
                runOnUiThread {
                    if (!deleted) toast(R.string.recording_not_deleted)
                    load()
                }
            }
        }
    }

    private class Holder(val row: ItemRecordingBinding) : RecyclerView.ViewHolder(row.root)

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = recordings.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(ItemRecordingBinding.inflate(layoutInflater, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.row) {
            val recording = recordings[position]
            val title = title(recording)
            recordingName.text = title
            recordingIcon.setImageResource(
                when (recording.incoming) {
                    true -> R.drawable.sym_call_received
                    false -> R.drawable.sym_call_made
                    null -> R.drawable.sym_radio_button_checked
                }
            )
            recordingIcon.contentDescription = recording.incoming?.let { getString(if (it) R.string.recording_incoming else R.string.recording_outgoing) }
            val date = DateUtils.formatDateTime(
                this@RecordingsActivity, recording.startedAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
            )
            recordingDetails.text = if (recording.length > 0) "$date · ${duration(recording.length)}" else date
            recordingShare.contentDescription = getString(R.string.recording_share_of, title)
            recordingShare.setOnClickListener { share(recording) }
            recordingDelete.contentDescription = getString(R.string.recording_delete_of, title)
            recordingDelete.setOnClickListener { delete(recording) }
            root.setOnClickListener { playback.play(recording) }
            card(root, first = position == 0, last = position == recordings.lastIndex)
        }

        /** The list is one group of cards: round at its ends, nearly square between the rows. */
        private fun card(row: ViewGroup, first: Boolean, last: Boolean) {
            val outer = resources.getDimension(R.dimen.escale_corner_medium)
            val inner = resources.getDimension(R.dimen.escale_corner_extra_small)
            val radii = FloatArray(8) { if (if (it < 4) first else last) outer else inner }
            val shape = GradientDrawable().apply { setColor(getColor(R.color.escale_surface_container)); cornerRadii = radii }
            row.background = RippleDrawable(ColorStateList.valueOf(getColor(R.color.you_ripple_color)), shape, null)
            (row.layoutParams as ViewGroup.MarginLayoutParams).topMargin = if (first) 0 else resources.getDimensionPixelSize(R.dimen.recordings_gap)
        }
    }
}
