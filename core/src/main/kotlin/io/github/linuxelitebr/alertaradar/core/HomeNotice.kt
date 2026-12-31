package io.github.linuxelitebr.alertaradar.core

/** Avisos que dividem um só lugar na tela inicial, do primeiro ao último na fila. */
enum class HomeNotice {
    /** Há pontos marcados em movimento sem tipo. Some ao classificar ou descartar todos. */
    PENDING,

    /** A base do MapaRadar passou de um mês. Some ao importar a nova. */
    BASE_OLD,

    /** Pode haver versão nova. Some com um toque, por isso passa à frente do próximo, que é permanente. */
    UPDATE,

    /** Falta o MapaRadar. Fica enquanto não houver importação. */
    BASE_MISSING,
    ;

    companion object {
        fun pick(pending: Boolean, hasBase: Boolean, baseOld: Boolean, updateDue: Boolean): HomeNotice? = when {
            pending -> PENDING
            hasBase && baseOld -> BASE_OLD
            updateDue -> UPDATE
            !hasBase -> BASE_MISSING
            else -> null
        }
    }
}
