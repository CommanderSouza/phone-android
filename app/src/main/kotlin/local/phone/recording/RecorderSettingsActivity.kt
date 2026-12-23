// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import local.phone.recording.plan.RecordingCodec
import local.phone.recording.plan.RecordingSource
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getMyContactsCursor
import org.fossify.commons.extensions.launchViewIntent
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.ContactsHelper
import org.fossify.commons.helpers.MyContactsContentProvider
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.models.RadioItem
import org.fossify.phone.R
import org.fossify.phone.activities.SimpleActivity
import org.fossify.phone.databinding.ActivityRecorderSettingsBinding
import org.fossify.phone.databinding.DialogRecorderFileNameBinding
import org.fossify.phone.databinding.ItemRecorderRowBinding
import org.fossify.phone.databinding.ItemRecorderSectionBinding
import org.fossify.phone.databinding.ItemRecorderSwitchBinding
import org.fossify.phone.dialogs.SelectContactDialog
import rikka.shizuku.Shizuku
import java.time.LocalDateTime

/** The settings of call recording. The rows are built anew when one of them changes which others there are. */
class RecorderSettingsActivity : SimpleActivity() {
    private val binding by viewBinding(ActivityRecorderSettingsBinding::inflate)
    private val settings by lazy { RecorderSettings(this) }

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) {
            contentResolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            settings.folder = folder
            show()
        }
    }

    private val shizukuCame = Shizuku.OnBinderReceivedListener { show() }
    private val shizukuWent = Shizuku.OnBinderDeadListener { show() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomSystem = listOf(binding.recorderSettingsScrollview))
        setupMaterialScrollListener(binding.recorderSettingsScrollview, binding.recorderSettingsAppbar)
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.recorderSettingsAppbar, NavigationIcon.Arrow)
        show()
        Shizuku.addBinderReceivedListener(shizukuCame)
        Shizuku.addBinderDeadListener(shizukuWent)
    }

    override fun onPause() {
        super.onPause()
        Shizuku.removeBinderReceivedListener(shizukuCame)
        Shizuku.removeBinderDeadListener(shizukuWent)
    }

    private fun show() {
        binding.settingsHolder.removeAllViews()
        val problem = ShizukuLink.problem(this)
        row("Shizuku", getString(problem?.let(RecorderNotice::text) ?: R.string.recorder_ready)) {
            if (problem == null) RecorderNotice.open(this) else RecorderNotice.help(this, problem, ::show)
        }
        row(getString(R.string.recordings)) { startActivity(Intent(this, RecordingsActivity::class.java)) }

        section(R.string.recorder_automatic)
        direction(RecorderSettings.INCOMING, R.string.recorder_incoming, R.string.recorder_whose_incoming, R.string.recorder_chosen_incoming)
        if (settings.direction(RecorderSettings.INCOMING).on) {
            switch(R.string.recorder_ignore_hidden, settings.ignoreHidden) { settings.ignoreHidden = it }
        }
        direction(RecorderSettings.OUTGOING, R.string.recorder_outgoing, R.string.recorder_whose_outgoing, R.string.recorder_chosen_outgoing)

        section(R.string.recorder_files)
        row(getString(R.string.recorder_folder), folderName(settings.folder), ::chooseFolder)
        choice(R.string.recorder_format, listOf(R.string.recorder_format_opus, R.string.recorder_format_aac).map(::getString), settings.codec.ordinal) {
            settings.codec = RecordingCodec.entries[it]
        }
        choice(R.string.recorder_quality, qualities(), settings.quality) { settings.quality = it }
        row(getString(R.string.recorder_file_name), settings.fileName, ::editFileName)

        section(R.string.recorder_sound)
        choice(R.string.recorder_source, RecordingSource.entries.map { getString(it.title) }, settings.source.ordinal) {
            settings.source = RecordingSource.entries[it]
        }
        if (settings.source.canSplit) switch(R.string.recorder_split, settings.split) { settings.split = it }

        section(R.string.recorder_about)
        row(getString(R.string.recorder_law), getString(R.string.recorder_law_text))
        row(getString(R.string.recorder_credit), getString(R.string.recorder_credit_text)) { launchViewIntent(ORIGINAL) }

        updateTextColors(binding.settingsHolder)
    }

    private fun direction(name: String, title: Int, whose: Int, chosenTitle: Int) {
        val rules = settings.direction(name)
        switch(title, rules.on) {
            settings.setDirection(name, rules.copy(on = it))
            show()
        }
        if (!rules.on) return
        val whoNames = listOf(R.string.recorder_everyone, R.string.recorder_unknown, R.string.recorder_except_chosen, R.string.recorder_only_chosen)
        choice(whose, whoNames.map(::getString), rules.who.ordinal) { settings.setDirection(name, rules.copy(who = Who.entries[it])) }
        if (rules.usesChosen) {
            val names = rules.chosen.joinToString { it.name }.ifEmpty { getString(R.string.recorder_chosen_none) }
            row(getString(chosenTitle), names) { editChosen(name) }
        }
    }

    private fun qualities(): List<String> {
        val names = listOf(R.string.recorder_quality_standard, R.string.recorder_quality_high, R.string.recorder_quality_best)
        return names.zip(settings.codec.bitRates) { name, rate -> getString(name, rate / 1000) }
    }

    private fun section(title: Int) {
        val view = ItemRecorderSectionBinding.inflate(layoutInflater, binding.settingsHolder, true).root
        view.setText(title)
    }

    private fun row(title: String, value: String? = null, onClick: (() -> Unit)? = null) {
        val row = ItemRecorderRowBinding.inflate(layoutInflater, binding.settingsHolder, true)
        row.recorderRowLabel.text = title
        row.recorderRowValue.text = value
        row.recorderRowValue.visibility = if (value == null) View.GONE else View.VISIBLE
        if (onClick != null) row.root.setOnClickListener { onClick() }
    }

    private fun switch(title: Int, on: Boolean, onChange: (Boolean) -> Unit) {
        val row = ItemRecorderSwitchBinding.inflate(layoutInflater, binding.settingsHolder, true)
        row.recorderSwitch.setText(title)
        row.recorderSwitch.isChecked = on
        row.root.setOnClickListener {
            row.recorderSwitch.toggle()
            onChange(row.recorderSwitch.isChecked)
        }
    }

    private fun choice(title: Int, options: List<String>, chosen: Int, onChoice: (Int) -> Unit) {
        row(getString(title), options[chosen]) {
            RadioGroupDialog(this, ArrayList(options.mapIndexed { index, text -> RadioItem(index, text) }), chosen, title) {
                onChoice(it as Int)
                show()
            }
        }
    }

    private fun chooseFolder() {
        val options = arrayListOf(RadioItem(0, folderName(null)), RadioItem(1, getString(R.string.recorder_folder_other)))
        RadioGroupDialog(this, options, if (settings.folder == null) 0 else -1, R.string.recorder_folder) {
            if (it == 0) {
                settings.folder = null
                show()
            } else {
                pickFolder.launch(settings.folder ?: sharedRecordings)
            }
        }
    }

    /** The path as the picker names it, such as "primary:Music/Calls". */
    private fun folderName(folder: Uri?): String =
        if (folder == null) RecordingStore.DEFAULT_FOLDER.trimEnd('/') else DocumentsContract.getTreeDocumentId(folder).removePrefix("primary:")

    private fun editFileName() {
        val dialog = DialogRecorderFileNameBinding.inflate(layoutInflater)
        dialog.fileNameTags.text = getString(R.string.recording_file_name_tags, FileNames.tags.joinToString(" "))
        dialog.fileNamePattern.doAfterTextChanged {
            val name = FileNames.format(it.toString(), LocalDateTime.now(), getString(R.string.recording_file_name_name), "+5535999990000", incoming = true)
            dialog.fileNameExample.text = getString(R.string.recording_file_name_example, name + settings.codec.containerExtension)
        }
        dialog.fileNamePattern.setText(settings.fileName)
        getAlertDialogBuilder()
            .setPositiveButton(R.string.ok) { _, _ ->
                settings.fileName = dialog.fileNamePattern.text.toString().ifBlank { FileNames.DEFAULT }
                show()
            }
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.recorder_default) { _, _ ->
                settings.fileName = FileNames.DEFAULT
                show()
            }
            .apply { setupDialogStuff(dialog.root, this, R.string.recorder_file_name) }
    }

    /** The chosen contacts, all ticked: whoever is unticked goes. */
    private fun editChosen(name: String) {
        val rules = settings.direction(name)
        if (rules.chosen.isEmpty()) {
            addChosen(name)
            return
        }
        val kept = BooleanArray(rules.chosen.size) { true }
        fun keep() = settings.setDirection(name, rules.copy(chosen = rules.chosen.filterIndexed { index, _ -> kept[index] }))
        getAlertDialogBuilder()
            .setTitle(R.string.recorder_chosen)
            .setMultiChoiceItems(rules.chosen.map { it.name }.toTypedArray(), kept) { _, index, on -> kept[index] = on }
            .setPositiveButton(R.string.ok) { _, _ ->
                keep()
                show()
            }
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.recorder_add_contact) { _, _ ->
                keep()
                addChosen(name)
            }
            .show()
    }

    private fun addChosen(name: String) {
        ContactsHelper(this).getContacts(getAll = true, showOnlyContactsWithNumbers = true) { contacts ->
            val private = MyContactsContentProvider.getContacts(this, getMyContactsCursor(favoritesOnly = false, withPhoneNumbersOnly = true))
            val all = (contacts + private).sorted()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                SelectContactDialog(this, all) { contact ->
                    ensureBackgroundThread {
                        val chosen = ContactBook(this).choose(contact) ?: return@ensureBackgroundThread
                        val rules = settings.direction(name)
                        settings.setDirection(name, rules.copy(chosen = rules.chosen.filter { it.key != chosen.key } + chosen))
                        runOnUiThread(::show)
                    }
                }
            }
        }
    }

    private companion object {
        /** Where the picker opens at first: the phone's own folder for recordings, which other recorders use too. */
        val sharedRecordings: Uri = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents", "primary:${Environment.DIRECTORY_RECORDINGS}"
        )
        const val ORIGINAL = "https://github.com/kitsumed/ShizuCallRecorder"
    }
}
