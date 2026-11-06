package com.thecorner.domain.ai

import com.thecorner.domain.model.MerchantCategory
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Ce que l'utilisateur cherche à obtenir. */
@Serializable
enum class AiQueryIntent {
    /** Lister les cartes correspondant aux critères. */
    @SerialName("LIST")
    LIST,

    /** Combien reste-t-il au total sur les cartes correspondantes. */
    @SerialName("TOTAL_BALANCE")
    TOTAL_BALANCE,

    /** Combien de cartes correspondent. */
    @SerialName("COUNT")
    COUNT,

    /** Quelles cartes permettent d'atteindre un montant donné. */
    @SerialName("COMBINE_FOR_AMOUNT")
    COMBINE_FOR_AMOUNT,
}

@Serializable
enum class AiSortOrder {
    @SerialName("EXPIRATION_SOONEST") EXPIRATION_SOONEST,
    @SerialName("BALANCE_DESC") BALANCE_DESC,
    @SerialName("BALANCE_ASC") BALANCE_ASC,
    @SerialName("LAST_USED_OLDEST") LAST_USED_OLDEST,
    @SerialName("MERCHANT") MERCHANT,
}

/**
 * Requête structurée produite par le modèle.
 *
 * C'est **la seule chose** que le modèle a le droit de renvoyer. Il décrit une
 * intention et des critères ; il ne renvoie jamais de cartes, de soldes ni de
 * totaux. L'exécution a lieu localement, dans
 * [com.thecorner.domain.usecase.AnswerCardQuestionUseCase].
 *
 * Tous les montants sont en **centimes**, comme partout ailleurs dans
 * l'application : aucun flottant ne circule.
 */
@Serializable
data class AiCardQuery(
    val intent: AiQueryIntent = AiQueryIntent.LIST,

    /** Nom de marchand à rechercher, tel que compris dans la question. */
    val merchantContains: String? = null,

    /** Catégories demandées (« les supermarchés », « la culture »…). */
    val categories: List<MerchantCategory> = emptyList(),

    /** Solde minimum, en centimes. */
    val minBalanceMinor: Long? = null,

    /** Solde maximum, en centimes. */
    val maxBalanceMinor: Long? = null,

    /** Expire dans au plus N jours. */
    val expiringWithinDays: Int? = null,

    /** Cartes sans mouvement depuis au moins N jours. */
    val unusedForAtLeastDays: Int? = null,

    /** Inclure les cartes archivées, expirées ou épuisées. */
    val includeArchived: Boolean = false,

    /** Montant visé, en centimes, pour [AiQueryIntent.COMBINE_FOR_AMOUNT]. */
    val targetAmountMinor: Long? = null,

    val sort: AiSortOrder = AiSortOrder.EXPIRATION_SOONEST,

    /**
     * Reformulation de la question telle que le modèle l'a comprise.
     *
     * Affichée à l'utilisateur : c'est ce qui lui permet de repérer qu'il a été
     * mal compris, au lieu de prendre une réponse hors sujet pour argent
     * comptant.
     */
    val interpretation: String = "",
) {
    /** Vrai si aucun critère n'a été compris : la question était trop vague. */
    val hasNoCriteria: Boolean
        get() = merchantContains.isNullOrBlank() &&
            categories.isEmpty() &&
            minBalanceMinor == null &&
            maxBalanceMinor == null &&
            expiringWithinDays == null &&
            unusedForAtLeastDays == null &&
            targetAmountMinor == null
}

/** Lecture d'une mention de validité par le modèle. */
@Serializable
data class AiValidityReading(
    /** `FIXED_DATE`, `MONTHS_AFTER_ACTIVATION`, `PERMANENT` ou `UNKNOWN`. */
    val kind: String = "UNKNOWN",

    /** Date au format ISO (`2027-12-31`), si [kind] vaut `FIXED_DATE`. */
    val date: String? = null,

    /** Nombre de mois, si [kind] vaut `MONTHS_AFTER_ACTIVATION`. */
    val months: Int? = null,

    /** Explication courte, montrée à l'utilisateur avant qu'il ne valide. */
    val explanation: String = "",
)
