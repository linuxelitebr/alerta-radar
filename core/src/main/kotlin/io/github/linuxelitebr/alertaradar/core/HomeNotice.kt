package io.github.linuxelitebr.alertaradar.core

/** Avisos que dividem um só lugar na tela inicial, do primeiro ao último na fila. */
enum class HomeNotice {
    /** A base do MapaRadar passou de um mês. Some ao importar a nova. */
    BASE_OLD,

    /** Pode haver versão nova. Some com um toque, por isso passa à frente do próximo, que é permanente. */
    UPDATE,

    /** Falta o MapaRadar. Fica enquanto não houver importação. */
    BASE_MISSING,
    ;

    companion object {
        fun pick(hasBase: Boolean, baseOld: Boolean, updateDue: Boolean): HomeNotice? = when {
            hasBase && baseOld -> BASE_OLD
            updateDue -> UPDATE
            !hasBase -> BASE_MISSING
            else -> null
        }
    }
}
