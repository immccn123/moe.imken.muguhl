package moe.imken.muguhl

import android.content.ContentUris
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.radiobutton.MaterialRadioButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textview.MaterialTextView
import moe.imken.muguhl.databinding.FragmentPresetSwitcherBinding
import moe.imken.muguhl.presets.Preset
import moe.imken.muguhl.presets.PresetManager
import moe.imken.muguhl.views.CheckerboardColorView

class PresetSwitcherFragment(private val onSelectionChanged: () -> Unit = {}) :
    BottomSheetDialogFragment() {

    private var _binding: FragmentPresetSwitcherBinding? = null
    private val binding get() = _binding!!

    inner class PresetSelectionAdapter(private val items: List<Preset>) :
        RecyclerView.Adapter<PresetSelectionAdapter.SelectionViewHolder>() {

        private var lastSelection = -1

        inner class SelectionViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val title: MaterialTextView = view.findViewById(R.id.text_title)
            val radioButton: MaterialRadioButton = view.findViewById(R.id.ratio_button)
            val colorDot: CheckerboardColorView = view.findViewById(R.id.preset_color_dot)
            val renameButton: MaterialButton = view.findViewById(R.id.rename_button)
            val deleteButton: MaterialButton = view.findViewById(R.id.delete_button)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SelectionViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.list_item_preset, parent, false)
            return SelectionViewHolder(view)
        }

        override fun onBindViewHolder(holder: SelectionViewHolder, position: Int) {
            val presetManager = PresetManager(requireContext())
            val item = items[position]
            holder.title.text = item.name
            holder.colorDot.cornerRadiusDp = 10f
            holder.colorDot.previewColor = item.color
            holder.radioButton.isChecked = (presetManager.getCurrentPresetId() == item.id)
            if (holder.radioButton.isChecked) lastSelection = holder.adapterPosition

            holder.itemView.setOnClickListener {
                if (lastSelection != holder.adapterPosition) {
                    presetManager.switchPreset(item.id)
                    onSelectionChanged()
                    holder.radioButton.isChecked = true
                    this@PresetSwitcherFragment.dismiss()
                }
            }

            holder.renameButton.setOnClickListener {
                showRenameDialog(item)
            }

            holder.deleteButton.setOnClickListener {
                if (items.size <= 1) {
                    Toast.makeText(
                        requireContext(),
                        R.string.cannot_delete_last_preset,
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                this@PresetSwitcherFragment.dialog?.hide()
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.delete_preset_title)
                    .setMessage(R.string.delete_preset_message)
                    .setNegativeButton(R.string.no) { _, _ ->
                        this@PresetSwitcherFragment.dialog?.show()
                    }
                    .setPositiveButton(R.string.yes) { _, _ ->
                        if (presetManager.removePreset(item.id) > 0) {
                            refreshSwitchAdapter()
                            onSelectionChanged()
                        }
                        this@PresetSwitcherFragment.dialog?.show()
                    }
                    .setOnCancelListener {
                        this@PresetSwitcherFragment.dialog?.show()
                    }
                    .show()
            }
        }

        override fun getItemCount(): Int = items.size
    }

    private fun showRenameDialog(preset: Preset) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_create_preset, null)
        val nameInput = dialogView.findViewById<TextInputEditText>(R.id.preset_name_input)
        val copyCheckbox = dialogView.findViewById<MaterialCheckBox>(R.id.copy_preset_checkbox)
        copyCheckbox.visibility = View.GONE
        nameInput.setText(preset.name)
        nameInput.setSelection(preset.name.length)

        dialog?.hide()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.rename_preset_title)
            .setView(dialogView)
            .setNegativeButton(R.string.cancel) { _, _ -> dialog?.show() }
            .setPositiveButton(R.string.confirm) { _, _ ->
                val newName = nameInput.text?.toString()?.trim().orEmpty()
                if (newName.isNotEmpty()) {
                    val presetManager = PresetManager(requireContext())
                    presetManager.updatePreset(preset.copy(name = newName))
                    refreshSwitchAdapter()
                    onSelectionChanged()
                }
                dialog?.show()
            }
            .setOnCancelListener { dialog?.show() }
            .show()
    }

    private fun showCreatePresetDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_create_preset, null)
        val nameInput = dialogView.findViewById<TextInputEditText>(R.id.preset_name_input)
        val copyCheckbox = dialogView.findViewById<MaterialCheckBox>(R.id.copy_preset_checkbox)

        dialog?.hide()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.create_preset)
            .setView(dialogView)
            .setNegativeButton(R.string.cancel) { _, _ -> dialog?.show() }
            .setPositiveButton(R.string.confirm) { _, _ ->
                val presetManager = PresetManager(requireContext())
                val rawName = nameInput.text?.toString()?.trim().orEmpty()
                val presetName = rawName.ifEmpty {
                    getString(R.string.preset_default_numbered, presetManager.getAllPresets().size + 1)
                }
                val createdUri = if (copyCheckbox.isChecked) {
                    val currentPreset = presetManager.getCurrentPreset()
                    presetManager.createPreset(
                        Preset(
                            -1,
                            presetName,
                            currentPreset.x,
                            currentPreset.y,
                            currentPreset.width,
                            currentPreset.height,
                            currentPreset.color
                        )
                    )
                } else {
                    presetManager.createDefaultPreset(presetName)
                }

                createdUri?.let { uri ->
                    val newId = ContentUris.parseId(uri).toInt()
                    if (newId > 0) {
                        presetManager.switchPreset(newId)
                        onSelectionChanged()
                    }
                }
                refreshSwitchAdapter()
                dialog?.show()
            }
            .setOnCancelListener { dialog?.show() }
            .show()
    }

    override fun onStart() {
        super.onStart()
        dialog?.let {
            val bottomSheet =
                it.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.layoutParams?.height = ViewGroup.LayoutParams.MATCH_PARENT
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPresetSwitcherBinding.inflate(inflater, container, false)
        binding.recyclerView.layoutManager = LinearLayoutManager(context)
        refreshSwitchAdapter()

        binding.createPresetButton.setOnClickListener {
            showCreatePresetDialog()
        }

        return binding.root
    }

    fun refreshSwitchAdapter() {
        val presetManager = PresetManager(requireContext())
        val presets = presetManager.getAllPresets()
        binding.recyclerView.adapter = PresetSelectionAdapter(presets)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
