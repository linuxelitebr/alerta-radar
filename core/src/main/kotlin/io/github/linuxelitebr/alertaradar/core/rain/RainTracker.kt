package io.github.linuxelitebr.alertaradar.core.rain

/**
 * Decide quando consultar a chuva, para quais lugares, o que mostrar e o que falar. Não conhece rede, GPS nem voz.
 *
 * `now` é um relógio que só anda para a frente; `time` é a hora do dia. Ambos em milissegundos.
 * [last] é a previsão de antes de os alertas serem reiniciados: só aparece se a primeira consulta falhar.
 */
class RainTracker(private val last: RainForecast? = null) {
    private class Here(val place: Place, val at: Long)
    private class Saying(val warning: RainWarning, val since: Long)

    private val course = Course()
    private var here: Here? = null
    private var nextAt = Long.MIN_VALUE
    private var failures = 0
    private var knewCourse = false
    private var saying: Saying? = null
    private var attempts = 0
    private var lastAttemptAt = 0L

    /** Já avisou desta chuva. */
    private var warned = false

    var forecast: RainForecast? = null
        private set

    fun moved(place: Place, now: Long) {
        here = Here(place, now)
        course.add(place, now)
    }

    /** Os lugares a consultar agora, ou null se não é hora ou se a posição é velha. */
    fun request(now: Long): List<Place>? {
        val from = here?.takeIf { now - it.at <= POSITION_MS }?.place ?: return null
        if (now < nextAt) return null
        val ahead = course.ahead(from, now, MINUTES.drop(1))
        return listOf(from) + ahead.orEmpty()
    }

    fun answered(answer: RainAnswer, now: Long, time: Long) {
        val usable = answer is RainAnswer.Forecast && answer.series.firstOrNull()?.at(time) != null
        if (!usable) {
            failures++
            nextAt = now + if (answer == RainAnswer.NoAnswer) RETRY_MS[minOf(failures, RETRY_MS.size) - 1] else PERIOD_MS
            return
        }
        val new = RainForecast(answer.series, time)
        failures = 0
        // No começo da viagem ainda não há caminho: volta logo, uma vez, para olhar adiante.
        nextAt = now + if (new.moving || knewCourse) PERIOD_MS else COURSE_MS
        knewCourse = true
        forecast = new
        decide(new, now, time)
    }

    private fun decide(new: RainForecast, now: Long, time: Long) {
        val chances = new.chances(time)
        val index = chances.indexOfFirst { it != null && it.percent >= RainChance.LIKELY }
        if (index >= 0) {
            if (!warned) {
                saying = Saying(RainWarning(MINUTES[index], new.moving), now)
                attempts = 0
            }
            warned = true
        } else {
            saying = null
            // Entre os dois limites nada muda: uma chance que oscila não pode repetir o aviso.
            if (chances.all { it == null || it.percent < UNLIKELY }) warned = false
        }
    }

    fun view(time: Long): RainView? {
        if (forecast == null && failures == 0) return null
        val shown = forecast ?: last
        val chances = shown?.chances(time) ?: return RainView(null)
        val current = chances[0] ?: return RainView(null)
        val later = chances.drop(1).filterNotNull().maxOfOrNull { it.percent }
        val most = chances.filterNotNull().maxBy { it.votes }
        return RainView(current.percent, later, shown.moving, shown.askedAt, most.votes, most.of)
    }

    /** O aviso à espera de um momento calmo. Depois de [EXPIRY_MS], os minutos ditos já estariam errados. */
    fun toSay(now: Long): RainWarning? {
        val waiting = saying ?: return null
        if (attempts >= MAX_ATTEMPTS || now - waiting.since > EXPIRY_MS) {
            saying = null
            return null
        }
        return waiting.warning.takeIf { attempts == 0 || now - lastAttemptAt >= ATTEMPT_MS }
    }

    /** A fala começou. Um radar ainda pode cortá-la. */
    fun started(now: Long) {
        attempts++
        lastAttemptAt = now
    }

    /** A fala chegou ao fim. */
    fun said() {
        saying = null
    }

    companion object {
        /** Agora, meia hora e uma hora adiante. */
        val MINUTES = listOf(0, 30, 60)

        const val PERIOD_MS = 15 * 60_000L

        /** Abaixo disto, um novo aviso volta a valer. */
        private const val UNLIKELY = 40

        private const val COURSE_MS = 5 * 60_000L
        private const val POSITION_MS = 2 * 60_000L
        private const val EXPIRY_MS = 10 * 60_000L
        private const val ATTEMPT_MS = 20_000L
        private const val MAX_ATTEMPTS = 3
        private val RETRY_MS = listOf(60_000L, 2 * 60_000L, 5 * 60_000L)
    }
}
