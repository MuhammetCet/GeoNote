package com.example.geonote.ui.common

import android.content.Context
import com.google.android.material.dialog.MaterialAlertDialogBuilder

// Metinler firestore.rules içindeki listelerle aynı olmalı
object ReportReasons {
    val NOTE = arrayOf("Uygunsuz içerik", "Yanlış konum", "Spam", "Diğer")
    val USER = arrayOf("Uygunsuz kullanıcı adı", "Uygunsuz profil", "Taciz veya hakaret", "Sahte hesap", "Spam", "Diğer")
}

fun Context.showReportDialog(title: String, reasons: Array<String>, onSend: (String) -> Unit) {
    var selected = 0
    MaterialAlertDialogBuilder(this)
        .setTitle(title)
        .setSingleChoiceItems(reasons, selected) { _, which -> selected = which }
        .setPositiveButton("Gönder") { _, _ -> onSend(reasons[selected]) }
        .setNegativeButton("Vazgeç", null)
        .show()
}
