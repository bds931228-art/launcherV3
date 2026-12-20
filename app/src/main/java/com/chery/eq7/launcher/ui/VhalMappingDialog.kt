package com.chery.eq7.launcher.ui

import android.app.AlertDialog
import android.content.Context
import android.widget.Toast
import com.chery.eq7.launcher.data.VehicleDataRepository
import com.chery.eq7.launcher.data.VhalMappingConfig
import com.chery.eq7.launcher.model.Language

object VhalMappingDialog {
    fun show(context: Context, repo: VehicleDataRepository, lang: Language, onReloaded: () -> Unit) {
        val file = VhalMappingConfig.mapFile(context)
        val current = repo.vhalMapping
        val vendorActive = VhalMappingConfig.activeVendorCount(current)
        val msg = buildString {
            appendLine(if (lang == Language.AR) "ملف الخريطة:" else "Map file:")
            appendLine(file.absolutePath)
            appendLine()
            appendLine(
                if (lang == Language.AR) "الحالة: ${if (file.exists()) "موجود" else "غير موجود (الافتراضي مفعل)"}"
                else "Exists: ${file.exists()}"
            )
            appendLine(
                if (lang == Language.AR) "حقول Vendor المفعّلة: $vendorActive"
                else "Active vendor rules: $vendorActive"
            )
            appendLine()
            append(
                if (lang == Language.AR)
                    "صدّر القالب ثم عدّل معرفات propertyId المكتشفة عبر VhalScanner وأعد التحميل دون إعادة بناء APK."
                else
                    "Export the template, fill in propertyIds found via VhalScanner, then reload without rebuilding the APK."
            )
        }
        AlertDialog.Builder(context)
            .setTitle(Strings.vhalMapBtn(lang))
            .setMessage(msg)
            .setPositiveButton(if (lang == Language.AR) "إعادة تحميل" else "RELOAD") { _, _ ->
                repo.reloadVhalMapping()
                onReloaded()
                Toast.makeText(
                    context,
                    if (lang == Language.AR) "تمت إعادة تحميل خريطة VHAL" else "VHAL mapping reloaded",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNeutralButton(if (lang == Language.AR) "تصدير قالب" else "EXPORT TEMPLATE") { _, _ ->
                val res = VhalMappingConfig.exportTemplate(context, current)
                val toast = res.fold(
                    onSuccess = { path -> if (lang == Language.AR) "حُفظ في: $path" else "Saved: $path" },
                    onFailure = { e -> "Error: ${e.message}" }
                )
                Toast.makeText(context, toast, Toast.LENGTH_LONG).show()
            }
            .setNegativeButton(Strings.close(lang), null)
            .show()
    }
}
