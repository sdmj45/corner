package com.thecorner.domain.model

/** Catégorie du marchand, utilisée pour le filtrage et les statistiques. */
enum class MerchantCategory {
    SUPERMARKET,
    RESTAURANT,
    FASHION,
    ELECTRONICS,
    CULTURE,
    SPORT,
    HOME,
    BEAUTY,
    TRAVEL,
    ONLINE,
    MULTI_BRAND,
    OTHER,
    ;

    companion object {
        val DEFAULT = OTHER
    }
}
