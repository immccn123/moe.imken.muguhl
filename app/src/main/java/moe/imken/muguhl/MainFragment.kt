package moe.imken.muguhl

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AutoCompleteTextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import moe.imken.muguhl.databinding.FragmentMainBinding
import moe.imken.muguhl.presets.Preset
import moe.imken.muguhl.presets.PresetManager
import moe.imken.muguhl.services.FloatWindowService
import kotlin.math.roundToInt

class MainFragment : Fragment() {

    private var _binding: FragmentMainBinding? = null
    private val binding get() = _binding!!
    private lateinit var presetManager: PresetManager

    private var syncingChips = false

    private val requestOverlayPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    private val requestNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private fun requestOverlayPermission(ctx: Context) {
        if (!Settings.canDrawOverlays(ctx)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${ctx.packageName}")
            )
            requestOverlayPermissionLauncher.launch(intent)
        }
    }

    private fun maybeRequestNotificationPermission(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                ctx, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMainBinding.inflate(inflater, container, false)
        presetManager = PresetManager(requireContext())
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        FloatWindowService.OverlayState.syncFromStorage(requireContext())

        val autoCompleteTextView = binding.presetSelector.editText as? AutoCompleteTextView
        autoCompleteTextView?.setOnClickListener {
            PresetSwitcherFragment {
                val preset = presetManager.getCurrentPreset()
                bindPresetUi(preset)
                FloatWindowService.reloadPreset(requireContext())
            }.show(parentFragmentManager, "preset_switcher")
        }

        binding.chipLockPos.setOnCheckedChangeListener { _, isChecked ->
            if (!syncingChips) {
                FloatWindowService.setPosLocked(requireContext(), isChecked)
            }
        }

        binding.chipLockSize.setOnCheckedChangeListener { _, isChecked ->
            if (!syncingChips) {
                FloatWindowService.setSizeLocked(requireContext(), isChecked)
            }
        }

        binding.cardCoverColor.setOnClickListener {
            val current = presetManager.getCurrentPreset()
            ColorPickerDialog(requireContext(), current.color) { newColor ->
                val updated = current.copy(color = newColor)
                presetManager.updatePreset(updated)
                bindPresetUi(updated)
                FloatWindowService.reloadPreset(requireContext())
            }.show()
        }

        binding.btnToggleCoverVisibility.setOnClickListener {
            FloatWindowService.toggleCoverVisibility(requireContext())
        }

        binding.btnToggleLockAll.setOnClickListener {
            FloatWindowService.toggleLockAll(requireContext())
        }

        binding.buttonIoCover.setOnClickListener { v ->
            val ctx = v.context
            if (FloatWindowService.OverlayState.running) {
                FloatWindowService.stop(ctx)
            } else if (!Settings.canDrawOverlays(ctx)) {
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(R.string.permission_required)
                    .setMessage(R.string.permission_required_desc)
                    .setPositiveButton(R.string.go_to_settings) { _, _ ->
                        requestOverlayPermission(ctx)
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            } else {
                maybeRequestNotificationPermission(ctx)
                FloatWindowService.start(ctx)
            }
        }

        observeOverlayState()
        bindPresetUi(presetManager.getCurrentPreset())
    }

    private fun observeOverlayState() {
        val state = FloatWindowService.OverlayState

        state.currentPreset.observe(viewLifecycleOwner) { preset ->
            if (preset != null) {
                bindPresetUi(preset)
            }
        }

        state.isPosLocked.observe(viewLifecycleOwner) { locked ->
            syncingChips = true
            binding.chipLockPos.isChecked = locked
            syncingChips = false
            updateQuickButtons()
        }

        state.isSizeLocked.observe(viewLifecycleOwner) { locked ->
            syncingChips = true
            binding.chipLockSize.isChecked = locked
            syncingChips = false
            updateQuickButtons()
        }

        state.isServiceRunning.observe(viewLifecycleOwner) { running ->
            binding.buttonIoCover.setText(
                if (running) R.string.stop_cover else R.string.start_cover
            )
            binding.quickButtonsRow.visibility = if (running) View.VISIBLE else View.GONE
            updateQuickButtons()
        }

        state.isCoverVisible.observe(viewLifecycleOwner) {
            updateQuickButtons()
        }
    }

    private fun updateQuickButtons() {
        val state = FloatWindowService.OverlayState
        val visible = state.coverVisible
        val allLocked = state.fullyLocked

        binding.btnToggleCoverVisibility.setText(
            if (visible) R.string.quick_action_hide else R.string.quick_action_show
        )
        binding.btnToggleCoverVisibility.setIconResource(
            if (visible) R.drawable.ic_visibility_off_24 else R.drawable.ic_visibility_24
        )

        binding.btnToggleLockAll.setText(
            if (allLocked) R.string.quick_action_unlock else R.string.quick_action_lock
        )
        binding.btnToggleLockAll.setIconResource(
            if (allLocked) R.drawable.ic_lock_open_24 else R.drawable.ic_lock_24
        )
    }

    private fun bindPresetUi(preset: Preset) {
        val autoCompleteTextView = binding.presetSelector.editText as? AutoCompleteTextView
        autoCompleteTextView?.setText(preset.name, false)

        binding.coverColorPreview.previewColor = preset.color
        val hex = String.format("#%08X", preset.color)
        val alphaPct = (Color.alpha(preset.color) * 100f / 255f).roundToInt()
        binding.coverColorSummary.text = getString(R.string.cover_color_summary, hex, alphaPct)
    }

    override fun onResume() {
        super.onResume()
        FloatWindowService.OverlayState.syncFromStorage(requireContext())
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
