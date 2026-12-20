package com.chery.eq7.launcher.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Exports and imports launcher settings as clean human-readable JSON.
 * Works inside app-specific external files dir without Scoped Storage friction.
 */
object SettingsBackupManager {
    const val FILE_NAME = "chery_eq7_settings_backup.json"

    fun backupFile(context: Context): File {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        return File(dir, FILE_NAME)
    }

    fun export(context: Context, settings: SettingsStore): Result<String> {
        return runCatching {
            val file = backupFile(context)
            val json = settings.toJson().toString(2)
            file.writeText(json)
            file.absolutePath
        }
    }

    fun import(context: Context, settings: SettingsStore): Result<String> {
        return runCatching {
            val file = backupFile(context)
            if (!file.exists()) {
                throw IllegalStateException("Backup file not found: ${file.absolutePath}")
            }
            val obj = JSONObject(file.readText())
            settings.applyFromJson(obj)
            file.absolutePath
        }
    }
}
