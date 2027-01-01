package io.github.linuxelitebr.alertaradar.core

/** Pontos do mesmo grupo e muito próximos entre si geram um único aviso. */
enum class AlertGroup { ENFORCEMENT, BUMP, TOLL, POLICE, OTHER }

enum class AlertType(
    val label: String,
    val spoken: String,
    val group: AlertGroup,
    /** Fiscaliza velocidade: pode gerar o aviso extra de excesso. */
    val enforcesSpeed: Boolean = false,
    /** Começo do aviso curto para o segundo ponto de uma sequência, ou null se ele não tem aviso próprio. */
    val spokenAnother: String? = null,
) {
    FIXED_CAMERA("Radar fixo", "Radar fixo", AlertGroup.ENFORCEMENT, true, "Outro radar"),
    MOBILE_CAMERA("Radar móvel", "Possível radar móvel", AlertGroup.ENFORCEMENT, true, "Outro possível radar"),
    TRAFFIC_LIGHT_SPEED("Semáforo com radar", "Semáforo com radar", AlertGroup.ENFORCEMENT, true, "Outro radar"),
    TRAFFIC_LIGHT_CAMERA("Semáforo com câmera", "Semáforo com câmera", AlertGroup.ENFORCEMENT, spokenAnother = "Outra câmera"),
    SPEED_BUMP("Lombada", "Lombada", AlertGroup.BUMP, spokenAnother = "Outra lombada"),
    TOLL("Pedágio", "Pedágio", AlertGroup.TOLL),
    POLICE("Polícia rodoviária", "Polícia rodoviária", AlertGroup.POLICE),
    OTHER("Outros alertas", "Ponto de alerta", AlertGroup.OTHER),
}

data class AlertPoint(
    val latitude: Double,
    val longitude: Double,
    val type: AlertType,
    /** Limite em km/h, ou null quando a base não informa. */
    val speedLimit: Int?,
    /** Rumo do trânsito fiscalizado, em graus. Só quando é certo; null vale para todos os sentidos. */
    val heading: Int? = null,
) {
    /** Mede a velocidade, mas a base não diz o limite. */
    val hasUnknownLimit get() = type.enforcesSpeed && speedLimit == null

    /** O lugar basta para espalhar bem. O hash do enum é lento no Android, e juntar as bases faz centenas de milhares. */
    override fun hashCode() = 31 * latitude.hashCode() + longitude.hashCode()
}
