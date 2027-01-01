package io.github.linuxelitebr.alertaradar.core

/**
 * Um som e, se houver, uma fala. Sem [text], toca só o bipe.
 *
 * [background] é uma fala que não trata de radares: qualquer outro aviso a corta, e ela não volta.
 *
 * [late] é o que dizer quando a distância de [text] já não vale, até [usefulMs] depois do aviso: aí o carro já passou.
 */
data class Speech(
    val text: String?,
    val urgent: Boolean = false,
    val late: String? = null,
    val usefulMs: Long = 0,
    val point: AlertPoint? = null,
    val background: Boolean = false,
) {
    companion object {
        private const val ARRIVAL_MS = 2_000L
        private const val STATUS_MS = 60_000L

        /** Situação dos alertas, como a perda do GPS: continua valendo depois de esperar outra fala, e não pode se perder. */
        fun status(text: String) = Speech(text, late = text, usefulMs = STATUS_MS)

        fun of(event: AlertEvent, speedMps: Double) = Speech(
            text = Phrases.of(event),
            urgent = event is AlertEvent.SlowDown,
            late = Phrases.late(event),
            usefulMs = (event.distance / speedMps.coerceAtLeast(1.0) * 1_000).toLong() - ARRIVAL_MS,
            point = event.point,
        )
    }
}

/**
 * Decide o que falar a seguir, um aviso por vez. Nenhum radar perde a fala porque outro falava na hora:
 * o que esperou demais, ou foi cortado por um "Reduza" de outro lugar, sai depois, sem a distância.
 * As horas são em milissegundos, de um relógio que só anda para a frente.
 */
class SpeechQueue {
    private class Item(val speech: Speech, val createdAt: Long)

    private val items = ArrayDeque<Item>()
    private var current: Item? = null
    private var startedAt = 0L

    val speaking: Speech? get() = current?.speech

    /** Devolve true se a fala atual deve ser cortada, com [next] logo em seguida. */
    fun add(speech: Speech, now: Long): Boolean {
        if (!speech.urgent) {
            items.addLast(Item(speech, now))
            return current.let { it == null || it.speech.background }
        }
        // "Reduza! Limite 60." já diz tudo do mesmo lugar, menos que falta o limite de um vizinho.
        items.removeAll { !it.speech.urgent && it.speech.isNear(speech) && !it.speech.asksToCheck }
        val cut = current?.takeIf { !it.speech.urgent }
        // O pedido de conferir a placa é o fim da frase: cortada em qualquer ponto, ela se perde.
        val unsaid = cut != null && (cut.speech.asksToCheck || (!cut.speech.isNear(speech) && now - startedAt < SAID_MS))
        if (cut != null && unsaid && cut.speech.late != null) {
            items.addFirst(Item(cut.speech.copy(text = cut.speech.late), cut.createdAt))
        }
        items.addFirst(Item(speech, now))
        return current == null || cut != null
    }

    fun next(now: Long): Speech? {
        current = null
        while (current == null) {
            val item = items.removeFirstOrNull() ?: break
            current = item.valid(now)
        }
        startedAt = now
        return speaking
    }

    fun clear() {
        items.clear()
        current = null
    }

    private fun Item.valid(now: Long): Item? {
        val age = now - createdAt
        return when {
            age <= FRESH_MS -> this
            speech.late != null && age <= speech.usefulMs -> Item(speech.copy(text = speech.late), createdAt)
            else -> null
        }
    }

    private val Speech.asksToCheck get() = !urgent && point?.hasUnknownLimit == true

    private fun Speech.isNear(other: Speech): Boolean {
        val a = point ?: return false
        val b = other.point ?: return false
        return Geo.distance(a.latitude, a.longitude, b.latitude, b.longitude) <= NEAR_METERS
    }

    companion object {
        /** Depois disso, a distância dita já não vale. */
        const val FRESH_MS = 6_000L

        /** Bipe, tipo, distância e limite: cortada depois disso, a fala já disse o que importa. */
        private const val SAID_MS = 4_000L
        private const val NEAR_METERS = 80.0
    }
}
