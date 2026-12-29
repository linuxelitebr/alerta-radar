package io.github.linuxelitebr.alertaradar

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat

data class PairedDevice(val address: String, val name: String)

/**
 * Oferece iniciar os alertas quando o carro ou o intercomunicador conecta.
 * Não inicia sozinho: isso exigiria a permissão de localização o tempo todo.
 */
class BluetoothReminder : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        if (device?.address !in Settings.get(context).current.value.reminderDevices) return
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> if (!Monitor.state.value.running) show(context)
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> cancel(context)
        }
    }

    companion object {
        private const val CHANNEL = "reminder"
        private const val NOTIFICATION_ID = 3
        private const val TIMEOUT_MS = 10L * 60 * 1000

        fun isAllowed(context: Context) = Build.VERSION.SDK_INT < 31 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED

        /** Vazia com o Bluetooth desligado. */
        @SuppressLint("MissingPermission") // Verificada em isAllowed, que o lint não reconhece.
        fun pairedDevices(context: Context): List<PairedDevice> {
            if (!isAllowed(context)) return emptyList()
            return try {
                context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
                    .map { PairedDevice(it.address, it.name ?: it.address) }.sortedBy { it.name.lowercase() }
            } catch (_: SecurityException) {
                emptyList() // Permissão retirada neste instante.
            }
        }

        fun cancel(context: Context) =
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)

        private fun show(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.channel_reminder), NotificationManager.IMPORTANCE_HIGH),
            )
            val start = PendingIntent.getActivity(
                context, 3, MainActivity.startIntent(context), PendingIntent.FLAG_IMMUTABLE,
            )
            manager.notify(
                NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(context.getString(R.string.reminder_title))
                    .setContentText(context.getString(R.string.reminder_text))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setContentIntent(start)
                    .setAutoCancel(true)
                    // Alguns aparelhos conectam mais de uma vez seguida.
                    .setOnlyAlertOnce(true)
                    .setTimeoutAfter(TIMEOUT_MS)
                    .build(),
            )
        }
    }
}
