package app.forkbook.ui.imports

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import app.forkbook.R
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink

/**
 * Add › Use an AI chat (IMP-14): how the AI template works and the button that copies it. It sits in the Add
 * sheet because the template is copied before there's anything to paste (owner, 2026-11-05). Forkbook makes no AI call.
 */
@Composable
fun AiChatDialog(onDismiss: () -> Unit) {
    val copy = rememberTemplateCopy()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_ai_chat)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.ai_chat_steps), style = MaterialTheme.typography.bodyMedium)
                HelpLink(HelpEntry.AI_TEMPLATE)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    copy()
                    onDismiss()
                },
            ) { Text(stringResource(R.string.ai_template_copy)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Copy the AI template: the template in the app's language on the clipboard, here and where an older one's answer is refused. */
@Composable
fun rememberTemplateCopy(): () -> Unit {
    val context = LocalContext.current
    val copied = stringResource(R.string.ai_template_copied)
    val resources = LocalResources.current
    return {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(copied, AiTemplate.text(resources)))
        // Android 13 and later confirm a copy themselves.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
    }
}
