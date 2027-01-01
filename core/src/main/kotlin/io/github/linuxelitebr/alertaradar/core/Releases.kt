package io.github.linuxelitebr.alertaradar.core

/** Lê e compara os números das versões publicadas no GitHub. */
object Releases {
    private val TAG = Regex("""/releases/tag/v(\d+(?:\.\d+)*)$""")

    /** A versão no endereço ".../releases/tag/v0.10.0", ou null se não for um. */
    fun versionFrom(url: String?): String? = url?.let { TAG.find(it)?.groupValues?.get(1) }

    /** Compara número a número: 0.10.0 vem depois de 0.9.0. */
    fun isNewer(latest: String, installed: String): Boolean {
        val a = numbers(latest)
        val b = numbers(installed)
        for (i in 0 until maxOf(a.size, b.size)) {
            val difference = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (difference != 0) return difference > 0
        }
        return false
    }

    private fun numbers(version: String) =
        version.split('.').map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
}
