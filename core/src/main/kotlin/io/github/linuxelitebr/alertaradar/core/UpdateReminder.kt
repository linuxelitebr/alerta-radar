package io.github.linuxelitebr.alertaradar.core

/** Sem internet, o app não sabe se saiu versão nova. Só lembra de conferir, de tempos em tempos. */
object UpdateReminder {
    const val PERIOD_MS = 60L * 24 * 60 * 60 * 1000

    /**
     * Conta da instalação desta versão, e não da compilação: quem acabou de instalar acabou de ver a página de versões.
     * [seenAt] é a última vez que o usuário abriu essa página ou dispensou o aviso; 0 se nunca.
     * [bundledBase] indica o APK pessoal, com o MapaRadar embutido. A versão pública por cima tiraria essa base,
     * então ele só lembra depois de uma importação, que a atualização preserva.
     */
    fun isDue(now: Long, installedAt: Long, seenAt: Long, bundledBase: Boolean): Boolean {
        if (bundledBase) return false
        // Uma data no futuro vem de um relógio que esteve errado e calaria o aviso até lá.
        val since = if (seenAt in installedAt..now) seenAt else installedAt
        return now - since >= PERIOD_MS
    }
}
