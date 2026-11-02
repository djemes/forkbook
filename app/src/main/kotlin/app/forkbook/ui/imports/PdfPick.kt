package app.forkbook.ui.imports

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns

/** What the file picker and the share sheet offer for a cookbook (IMP-8). */
const val PDF_TYPE = "application/pdf"

/** A picked or shared file's own name, for the cookbook's title; null when the app that has it doesn't say. */
fun ContentResolver.displayName(uri: Uri): String? = runCatching {
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()
