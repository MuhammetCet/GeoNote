package com.example.geonote.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.Annotation
import android.text.SpannableString
import android.text.Spanned
import android.text.SpannedString
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import com.example.geonote.R

fun Context.openPrivacyPolicy() = openPage(R.string.privacy_policy_url)

fun Context.openTerms() = openPage(R.string.terms_url)

// Metindeki <annotation link="terms|privacy"> bölümlerini dokunulabilir bağlantı yapar
fun TextView.linkLegalPages() {
    val source = SpannedString(text)
    val linked = SpannableString(source)
    source.getSpans(0, source.length, Annotation::class.java).filter { it.key == "link" }.forEach { mark ->
        linked.setSpan(object : ClickableSpan() {
            override fun onClick(widget: View) =
                if (mark.value == "terms") context.openTerms() else context.openPrivacyPolicy()
        }, source.getSpanStart(mark), source.getSpanEnd(mark), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    text = linked
    movementMethod = LinkMovementMethod.getInstance()
}

private fun Context.openPage(@StringRes url: Int) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(url))))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, "Bağlantıyı açacak bir uygulama bulunamadı.", Toast.LENGTH_SHORT).show()
    }
}
