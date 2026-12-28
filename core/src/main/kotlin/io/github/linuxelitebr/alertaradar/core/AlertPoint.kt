package io.github.linuxelitebr.alertaradar.core

/** Pontos do mesmo grupo e muito próximos entre si geram um único aviso. */
enum class AlertGroup { ENFORCEMENT, BUMP, TOLL, POLICE, OTHER }

enum class AlertType(
    val label: String,
    val spoken: String,
    val group: AlertGroup,
    /** Fiscaliza velocidade: pode gerar o aviso extra de excesso. */
    val enforcesSpeed: Boolean = false,
) {
    FIXED_CAMERA("Radar fixo", "Radar fixo", AlertGroup.ENFORCEMENT, true),
    MOBILE_CAMERA("Radar móvel", "Possível radar móvel", AlertGroup.ENFORCEMENT, true),
    TRAFFIC_LIGHT_SPEED("Semáforo com radar", "Semáforo com radar", AlertGroup.ENFORCEMENT, true),
    TRAFFIC_LIGHT_CAMERA("Semáforo com câmera", "Semáforo com câmera", AlertGroup.ENFORCEMENT),
    SPEED_BUMP("Lombada", "Lombada", AlertGroup.BUMP),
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
)
