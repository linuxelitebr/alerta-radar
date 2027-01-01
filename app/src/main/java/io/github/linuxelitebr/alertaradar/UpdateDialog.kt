package io.github.linuxelitebr.alertaradar

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight

/** [bundledBase] indica o APK pessoal: a versão pública por cima tira o MapaRadar que veio nele. */
@Composable
fun UpdateDialog(
    status: UpdateStatus,
    installed: String,
    bundledBase: Boolean,
    openPage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val page = when (status) {
        is UpdateStatus.Available -> R.string.update_download
        UpdateStatus.Failed -> R.string.update_open_page
        UpdateStatus.Checking, UpdateStatus.Current -> null
    }
    val close = when (status) {
        UpdateStatus.Checking -> R.string.cancel
        UpdateStatus.Current -> R.string.ok
        is UpdateStatus.Available, UpdateStatus.Failed -> R.string.not_now
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            if (page != null) DialogButton(page) {
                onDismiss()
                openPage()
            } else DialogButton(close, onDismiss)
        },
        dismissButton = if (page != null) ({ DialogButton(close, onDismiss) }) else null,
        text = { Text(message(status, installed, bundledBase && page != null), color = Palette.Ink) },
        containerColor = Palette.Raised,
    )
}

@Composable
private fun DialogButton(label: Int, onClick: () -> Unit) =
    TextButton(onClick) { Text(stringResource(label), fontWeight = FontWeight.SemiBold) }

@Composable
private fun message(status: UpdateStatus, installed: String, warnBase: Boolean): String {
    val text = when (status) {
        UpdateStatus.Checking -> stringResource(R.string.update_checking)
        UpdateStatus.Current -> stringResource(R.string.update_current, installed)
        is UpdateStatus.Available -> stringResource(R.string.update_available, status.version, installed)
        UpdateStatus.Failed -> stringResource(R.string.update_failed)
    }
    return if (warnBase) text + "\n\n" + stringResource(R.string.update_bundled) else text
}
