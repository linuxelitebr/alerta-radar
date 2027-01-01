package io.github.linuxelitebr.alertaradar

import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import io.github.linuxelitebr.alertaradar.core.Geo
import org.junit.Test

/** Temporário: o Motorista.java, que o Android 17 encerra, dentro de um teste. Serve ao app release, que é outro pacote. */
class GpsDeTeste {
    @Test
    fun dirige() {
        val args = InstrumentationRegistry.getArguments()
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        device.executeShellCommand("appops set ${context.packageName} android:mock_location allow")
        val limit = args.getString("posicoes")!!.toInt()
        val rate = args.getString("ritmo")!!.toDouble()
        val skip = args.getString("rota")!!.toInt()
        var clock = maxOf(SystemClock.elapsedRealtime(), args.getString("relogio")!!.toLong())
        val gps = context.getSystemService(LocationManager::class.java)
        @Suppress("DEPRECATION")
        gps.addTestProvider(
            LocationManager.GPS_PROVIDER, false, false, false, false, true, true, true,
            Criteria.POWER_LOW, Criteria.ACCURACY_FINE,
        )
        gps.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
        val routes = device.executeShellCommand("cat /data/local/tmp/rotas.txt").trim().lines()
            .map { line -> line.trim().split(' ').map(String::toDouble).chunked(2) }
        val begin = SystemClock.elapsedRealtime()
        var sent = 0
        val step = 60 / 3.6
        for (route in generateSequence(skip) { it + 1 }.map { routes[it % routes.size] }) {
            var next = 0.0
            for ((a, b) in route.zipWithNext()) {
                val length = Geo.distance(a[0], a[1], b[0], b[1])
                while (next <= length && sent < limit) {
                    clock += 1000
                    val fix = Location(LocationManager.GPS_PROVIDER).apply {
                        latitude = a[0] + next / length * (b[0] - a[0])
                        longitude = a[1] + next / length * (b[1] - a[1])
                        speed = step.toFloat()
                        bearing = Geo.bearing(a[0], a[1], b[0], b[1]).toFloat()
                        accuracy = 5f
                        time = System.currentTimeMillis()
                        elapsedRealtimeNanos = clock * 1_000_000L
                    }
                    gps.setTestProviderLocation(LocationManager.GPS_PROVIDER, fix)
                    sent++
                    next += step
                    Thread.sleep(maxOf(0, begin + (sent * 1000 / rate).toLong() - SystemClock.elapsedRealtime()))
                }
                next -= length
            }
            if (sent >= limit) break
        }
        device.executeShellCommand("log -t GPSTESTE relogio=$clock")
        device.executeShellCommand("setprop debug.gpsteste $clock")
    }
}
