import android.content.Context;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.os.Looper;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.FileReader;

/**
 * Troca o GPS do emulador por um trajeto, com velocidade e rumo, que os comandos do emulador informam errado.
 * Roda por app_process, fora do app, para não entrar na medição.
 * Uso: Motorista rotas.txt posicoes posicoesPorSegundo rotaInicial relogioMs
 * Cada linha das rotas é "lat lon lat lon ...". Cada posição avança 1 s no relógio do trajeto, que não pode
 * voltar entre uma chamada e outra: o Android descartaria as posições. Por isso ele é impresso no fim.
 */
public class Motorista {
    private static final double SPEED_MPS = 60 / 3.6;
    private static LocationManager gps;
    private static long begin, sent, clock, limit;
    private static double rate;

    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        Class<?> activityThread = Class.forName("android.app.ActivityThread");
        Object thread = activityThread.getMethod("systemMain").invoke(null);
        Context context = (Context) activityThread.getMethod("getSystemContext").invoke(thread);
        gps = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        // Sem removeTestProvider: entre remover e pôr de novo, o GPS do emulador falaria com o app.
        gps.addTestProvider("gps", false, false, false, false, true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE);
        gps.setTestProviderEnabled("gps", true);
        limit = Long.parseLong(args[1]);
        rate = Double.parseDouble(args[2]);
        begin = SystemClock.elapsedRealtime();
        clock = Math.max(begin, Long.parseLong(args[4]));
        int skip = Integer.parseInt(args[3]);
        while (sent < limit) {
            try (BufferedReader routes = new BufferedReader(new FileReader(args[0]))) {
                String line;
                for (int i = 0; (line = routes.readLine()) != null && sent < limit; i++) if (i >= skip) drive(line);
            }
            skip = 0;
        }
        System.out.println("posicoes " + sent + " relogio " + clock);
        System.exit(0);
    }

    private static void drive(String line) throws Exception {
        String[] v = line.trim().split(" ");
        double next = 0;
        for (int i = 0; i + 3 < v.length; i += 2) {
            double lat = Double.parseDouble(v[i]), lon = Double.parseDouble(v[i + 1]);
            double toLat = Double.parseDouble(v[i + 2]), toLon = Double.parseDouble(v[i + 3]);
            double north = (toLat - lat) * 111195, east = (toLon - lon) * 111195 * Math.cos(Math.toRadians(lat));
            double length = Math.hypot(east, north);
            float bearing = (float) ((Math.toDegrees(Math.atan2(east, north)) + 360) % 360);
            for (; length > 0 && next <= length && sent < limit; next += SPEED_MPS) {
                double k = next / length;
                push(lat + (toLat - lat) * k, lon + (toLon - lon) * k, bearing);
            }
            next -= length;
        }
    }

    private static void push(double lat, double lon, float bearing) throws Exception {
        Location fix = new Location("gps");
        fix.setLatitude(lat);
        fix.setLongitude(lon);
        fix.setSpeed((float) SPEED_MPS);
        fix.setBearing(bearing);
        fix.setAccuracy(5);
        fix.setTime(System.currentTimeMillis());
        clock += 1000;
        fix.setElapsedRealtimeNanos(clock * 1_000_000L);
        gps.setTestProviderLocation("gps", fix);
        sent++;
        Thread.sleep(Math.max(0, begin + (long) (sent * 1000 / rate) - SystemClock.elapsedRealtime()));
    }
}
