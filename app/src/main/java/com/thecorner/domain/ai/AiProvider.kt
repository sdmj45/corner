package com.thecorner.domain.ai

/** Issue d'un appel à l'assistant. */
sealed interface AiOutcome<out T> {
    data class Success<T>(val value: T) : AiOutcome<T>
    data class Failure(val error: AiError) : AiOutcome<Nothing>
}

/** Disponibilité de l'assistant, telle que présentée dans l'interface. */
enum class AiAvailability {
    /** Désactivé dans les réglages. */
    DISABLED,

    /** Activé mais sans clé : l'utilisateur doit en saisir une. */
    MISSING_KEY,

    /** Plafond local ou quota distant atteint. */
    QUOTA_REACHED,

    READY,
}

/**
 * Fournisseur d'assistance par modèle de langage.
 *
 * Volontairement réduit à deux opérations, toutes deux **textuelles**. Aucune
 * méthode ne prend d'image ni de carte : il est ainsi structurellement
 * impossible qu'un numéro de carte ou un code PIN atteigne un service distant.
 *
 * Un seul fournisseur est prévu (Gemini). L'interface existe pour que
 * l'application compile et fonctionne intégralement sans lui, pas pour préparer
 * un catalogue de fournisseurs — le cahier des charges l'exclut explicitement.
 */
interface AiProvider {

    suspend fun availability(): AiAvailability

    /**
     * Traduit une question en langage naturel en requête structurée.
     *
     * Le modèle ne reçoit **que la question**, jamais le contenu du portefeuille.
     * Il ne renvoie **qu'une requête** : la sélection des cartes et tous les
     * calculs sont faits localement, sur la base de données. Le modèle ne voit
     * donc aucun solde et ne peut en inventer aucun.
     */
    suspend fun interpretQuestion(question: String): AiOutcome<AiCardQuery>

    /**
     * Interprète une mention de validité que l'analyseur local n'a pas su lire.
     *
     * N'est appelée qu'en dernier recours, et uniquement avec la phrase de
     * validité — jamais avec le reste de la fiche.
     */
    suspend fun interpretValidityPhrase(phrase: String): AiOutcome<AiValidityReading>

    /**
     * Modèles réellement accessibles avec la clé configurée.
     *
     * Interroger le service vaut mieux que maintenir dans l'application une
     * liste qui se périmera : le catalogue gratuit change, et un identifiant
     * codé en dur finit toujours par renvoyer 404.
     */
    suspend fun listModels(): AiOutcome<List<String>>
}
