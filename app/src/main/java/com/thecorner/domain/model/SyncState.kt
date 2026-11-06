package com.thecorner.domain.model

/**
 * État de synchronisation d'un enregistrement local.
 *
 * Exigence explicite : une écriture locale réussie ne signifie jamais que la
 * synchronisation cloud a réussi. Les deux informations sont distinctes et visibles.
 */
enum class SyncState {
    /** Jamais envoyé au cloud (ou synchronisation désactivée). */
    LOCAL_ONLY,

    /** Modifié localement, en attente d'envoi. */
    PENDING,

    /** Identique à la version distante connue. */
    SYNCED,

    /** Modification concurrente détectée, nécessite une résolution. */
    CONFLICT,
}
