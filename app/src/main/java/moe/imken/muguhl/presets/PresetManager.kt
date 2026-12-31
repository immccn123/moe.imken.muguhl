package moe.imken.muguhl.presets

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import androidx.core.database.getIntOrNull
import androidx.core.database.getStringOrNull
import moe.imken.muguhl.R

class PresetManager(private val context: Context) {

    private val contentResolver = context.contentResolver

    private val presetsUri: Uri = Uri.parse("content://${PresetContract.AUTHORITY}/presets")
    private val kvUri: Uri = Uri.parse("content://${PresetContract.AUTHORITY}/kv_config")

    fun getAllPresets(): List<Preset> {
        val cursor = contentResolver.query(presetsUri, null, null, null, null)
        val presets = mutableListOf<Preset>()

        cursor?.use {
            while (it.moveToNext()) {
                val id = it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_ID))!!
                val name =
                    it.getStringOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_NAME))!!
                val x = it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_X))!!
                val y = it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_Y))!!
                val width =
                    it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_WIDTH))!!
                val height =
                    it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_HEIGHT))!!
                val color =
                    it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_COLOR))!!

                presets.add(Preset(id, name, x, y, width, height, color))
            }
        }

        return presets
    }

    fun getPresetById(presetId: Int): Preset? {
        val selection = "${PresetContract.PresetEntry.COLUMN_ID} = ?"
        val selectionArgs = arrayOf(presetId.toString())
        val cursor = contentResolver.query(presetsUri, null, selection, selectionArgs, null)

        cursor?.use {
            if (it.moveToFirst()) {
                val id = it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_ID))!!
                val name =
                    it.getStringOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_NAME))!!
                val x = it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_X))!!
                val y = it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_Y))!!
                val width =
                    it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_WIDTH))!!
                val height =
                    it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_HEIGHT))!!
                val color =
                    it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_COLOR))!!

                return Preset(id, name, x, y, width, height, color)
            }
        }

        return null
    }

    fun getCurrentPresetId(): Int {
        return getSetting(SettingsItem.CURRENT_PRESET, "1").toIntOrNull() ?: 1
    }

    fun getCurrentPreset(): Preset {
        val current = getPresetById(getCurrentPresetId())
        if (current != null) return current

        val all = getAllPresets()
        if (all.isNotEmpty()) {
            switchPreset(all.first().id)
            return all.first()
        }

        val fallbackName = context.getString(R.string.default_preset_name)
        val createdUri = createDefaultPreset(fallbackName)
        val createdId = createdUri?.let { ContentUris.parseId(it).toInt() } ?: 1
        switchPreset(createdId)
        return getPresetById(createdId)!!
    }

    fun getPresetByName(presetName: String): Preset? {
        val selection = "${PresetContract.PresetEntry.COLUMN_NAME} = ?"
        val selectionArgs = arrayOf(presetName)
        val cursor = contentResolver.query(presetsUri, null, selection, selectionArgs, null)

        cursor?.use {
            if (it.moveToFirst()) {
                val id = it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_ID))!!
                val name =
                    it.getStringOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_NAME))!!
                val x = it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_X))!!
                val y = it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_Y))!!
                val width =
                    it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_WIDTH))!!
                val height =
                    it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_HEIGHT))!!
                val color =
                    it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_COLOR))!!

                return Preset(id, name, x, y, width, height, color)
            }
        }

        return null
    }

    fun createPreset(preset: Preset): Uri? {
        val values = ContentValues().apply {
            put(PresetContract.PresetEntry.COLUMN_NAME, preset.name)
            put(PresetContract.PresetEntry.COLUMN_X, preset.x)
            put(PresetContract.PresetEntry.COLUMN_Y, preset.y)
            put(PresetContract.PresetEntry.COLUMN_WIDTH, preset.width)
            put(PresetContract.PresetEntry.COLUMN_HEIGHT, preset.height)
            put(PresetContract.PresetEntry.COLUMN_COLOR, preset.color)
        }
        return contentResolver.insert(presetsUri, values)
    }

    fun createDefaultPreset(name: String): Uri? {
        return createPreset(
            Preset(
                id = -1,
                name = name,
                x = PresetContentProvider.DEFAULT_PRESET_X,
                y = PresetContentProvider.DEFAULT_PRESET_Y,
                width = PresetContentProvider.DEFAULT_PRESET_WIDTH,
                height = PresetContentProvider.DEFAULT_PRESET_HEIGHT,
                color = PresetContentProvider.DEFAULT_PRESET_COLOR
            )
        )
    }

    fun updatePreset(preset: Preset): Int {
        val values = ContentValues().apply {
            put(PresetContract.PresetEntry.COLUMN_NAME, preset.name)
            put(PresetContract.PresetEntry.COLUMN_X, preset.x)
            put(PresetContract.PresetEntry.COLUMN_Y, preset.y)
            put(PresetContract.PresetEntry.COLUMN_WIDTH, preset.width)
            put(PresetContract.PresetEntry.COLUMN_HEIGHT, preset.height)
            put(PresetContract.PresetEntry.COLUMN_COLOR, preset.color)
        }
        val where = "${PresetContract.PresetEntry.COLUMN_ID} = ?"
        val selectionArgs = arrayOf(preset.id.toString())
        return contentResolver.update(presetsUri, values, where, selectionArgs)
    }

    fun removePreset(presetId: Int): Int {
        var firstId: Int? = null

        contentResolver.query(
            presetsUri,
            null,
            "${PresetContract.PresetEntry.COLUMN_ID} != ?",
            arrayOf(presetId.toString()),
            null
        )?.use {
            if (it.count == 0) {
                return 0
            }
            if (it.moveToFirst()) {
                firstId = it.getIntOrNull(it.getColumnIndex(PresetContract.PresetEntry.COLUMN_ID))
            }
        }

        if (presetId == getCurrentPresetId() && firstId != null) {
            switchPreset(firstId!!)
        }

        val where = "${PresetContract.PresetEntry.COLUMN_ID} = ?"
        val selectionArgs = arrayOf(presetId.toString())
        return contentResolver.delete(presetsUri, where, selectionArgs)
    }

    fun switchPreset(presetId: Int) {
        setSetting(SettingsItem.CURRENT_PRESET, presetId.toString())
    }

    fun getSetting(key: String, defaultValue: String): String {
        val selection = "${PresetContract.KvEntry.COLUMN_KEY} = ?"
        val selectionArgs = arrayOf(key)
        val cursor = contentResolver.query(kvUri, null, selection, selectionArgs, null)

        cursor?.use {
            if (it.moveToFirst()) {
                return it.getStringOrNull(it.getColumnIndex(PresetContract.KvEntry.COLUMN_VALUE))
                    ?: defaultValue
            }
        }
        return defaultValue
    }

    fun setSetting(key: String, value: String) {
        val values = ContentValues().apply {
            put(PresetContract.KvEntry.COLUMN_KEY, key)
            put(PresetContract.KvEntry.COLUMN_VALUE, value)
        }
        contentResolver.insert(kvUri, values)
    }

    fun isPosLocked(): Boolean = getSetting(SettingsItem.POS_LOCKED, "0") == "1"

    fun setPosLocked(locked: Boolean) {
        setSetting(SettingsItem.POS_LOCKED, if (locked) "1" else "0")
    }

    fun isSizeLocked(): Boolean = getSetting(SettingsItem.SIZE_LOCKED, "0") == "1"

    fun setSizeLocked(locked: Boolean) {
        setSetting(SettingsItem.SIZE_LOCKED, if (locked) "1" else "0")
    }
}
