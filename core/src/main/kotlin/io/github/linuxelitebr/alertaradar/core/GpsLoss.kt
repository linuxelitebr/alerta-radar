package io.github.linuxelitebr.alertaradar.core

/**
 * Quando dizer que não há alertas por falta de GPS. Repete enquanto durar: com o celular guardado,
 * quem não ouviu a primeira vez continuaria contando com os avisos. Horas em milissegundos.
 */
class GpsLoss(startedAt: Long) {
    private var usableAt = startedAt
    private var hadFix = false
    private var spokenAt: Long? = null

    /** Última posição com precisão para avisar. */
    val lastUsableAt get() = usableAt
    val isFirstFix get() = !hadFix

    /** O motorista já ouviu que não há alertas. */
    val isSpoken get() = spokenAt != null

    fun onUsable(now: Long) {
        usableAt = now
        hadFix = true
    }

    /** Devolve true uma vez por volta do sinal, se a perda tinha sido falada. */
    fun recovered(): Boolean = isSpoken.also { spokenAt = null }

    /** Devolve true se é hora de falar. Com [certain], como no GPS desligado, não espera para ter certeza. */
    fun isDue(now: Long, certain: Boolean = false): Boolean {
        val last = spokenAt
        // O primeiro sinal demora mais que uma falha no meio do caminho.
        val due = if (last != null) now - last >= REPEAT_MS
        else certain || now - usableAt > if (hadFix) LOSS_MS else FIRST_FIX_MS
        if (due) spokenAt = now
        return due
    }

    companion object {
        const val LOSS_MS = 15_000L
        const val FIRST_FIX_MS = 60_000L
        const val REPEAT_MS = 5 * 60_000L
    }
}
