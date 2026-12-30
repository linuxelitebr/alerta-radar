package io.github.linuxelitebr.alertaradar

import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun QuickStart(state: ScreenState, actions: ScreenActions, back: () -> Unit) = Scrollable {
    Title(stringResource(R.string.quick_title), back)
    val canAdd = Build.VERSION.SDK_INT >= 33
    Section(R.string.tile_title, if (canAdd) R.string.tile_detail else R.string.tile_manual)
    if (canAdd) SecondaryButton(stringResource(R.string.tile_add), onClick = actions.addTile)

    Spacer(Modifier.height(16.dp))
    Section(R.string.reminder_setting, R.string.reminder_detail)
    if (!state.bluetoothAllowed) {
        SecondaryButton(stringResource(R.string.reminder_choose), onClick = actions.allowBluetooth)
        return@Scrollable
    }
    val chosen = state.settings.reminderDevices
    if (state.notificationsOff && chosen.isNotEmpty()) {
        Problem(R.string.need_notifications, R.string.open_settings, actions.openAppSettings)
        Spacer(Modifier.height(12.dp))
    }
    if (state.pairedDevices.isEmpty()) {
        Text(stringResource(R.string.reminder_empty), Modifier.padding(bottom = 16.dp))
        SecondaryButton(stringResource(R.string.open_bluetooth), onClick = actions.openBluetoothSettings)
    }
    state.pairedDevices.forEach { device ->
        SwitchRow(device.name, device.address in chosen) { on ->
            actions.update {
                it.copy(reminderDevices = if (on) it.reminderDevices + device.address else it.reminderDevices - device.address)
            }
        }
    }
}

@Composable
private fun Section(title: Int, detail: Int) {
    Text(
        stringResource(title), Modifier.padding(top = 20.dp).semantics { heading() },
        fontWeight = FontWeight.SemiBold,
    )
    Text(stringResource(detail), Modifier.padding(top = 4.dp, bottom = 16.dp), color = Palette.Muted)
}
