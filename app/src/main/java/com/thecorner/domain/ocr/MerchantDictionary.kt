package com.thecorner.domain.ocr

import com.thecorner.core.utils.TextNormalizer
import com.thecorner.domain.model.MerchantCategory

/** Une enseigne connue, avec ses graphies alternatives. */
data class KnownMerchant(
    val canonicalName: String,
    val category: MerchantCategory,
    val aliases: List<String>,
)

/**
 * Annuaire local des enseignes françaises courantes.
 *
 * Son seul rôle est de **reconnaître un nom déjà présent dans l'image** et d'en
 * déduire une catégorie. Il ne contient aucune URL, aucun point d'accès réseau
 * et ne déclenche aucune requête : c'est une simple table de correspondance
 * embarquée dans l'application.
 *
 * Les alias sont stockés sous forme normalisée (minuscules, sans accents) pour
 * que « Décathlon », « DECATHLON » et « decathlon » se valent.
 */
object MerchantDictionary {

    private fun merchant(
        name: String,
        category: MerchantCategory,
        vararg aliases: String,
    ) = KnownMerchant(
        canonicalName = name,
        category = category,
        aliases = (listOf(name) + aliases).map(TextNormalizer::normalizeCollapsed).distinct(),
    )

    val merchants: List<KnownMerchant> = listOf(
        // Alimentation
        merchant("Carrefour", MerchantCategory.SUPERMARKET, "carrefour market", "carrefour city"),
        merchant("E.Leclerc", MerchantCategory.SUPERMARKET, "leclerc", "e leclerc"),
        merchant("Intermarché", MerchantCategory.SUPERMARKET, "intermarche"),
        merchant("Auchan", MerchantCategory.SUPERMARKET),
        merchant("Monoprix", MerchantCategory.SUPERMARKET),
        merchant("Franprix", MerchantCategory.SUPERMARKET),
        merchant("Casino", MerchantCategory.SUPERMARKET, "geant casino"),
        merchant("Super U", MerchantCategory.SUPERMARKET, "hyper u", "u express", "magasins u"),
        merchant("Lidl", MerchantCategory.SUPERMARKET),
        merchant("Aldi", MerchantCategory.SUPERMARKET),
        merchant("Cora", MerchantCategory.SUPERMARKET),
        merchant("Picard", MerchantCategory.SUPERMARKET),
        merchant("Grand Frais", MerchantCategory.SUPERMARKET),
        merchant("Biocoop", MerchantCategory.SUPERMARKET),
        merchant("Naturalia", MerchantCategory.SUPERMARKET),

        // Culture et loisirs
        merchant("Fnac", MerchantCategory.CULTURE, "fnac darty"),
        merchant("Cultura", MerchantCategory.CULTURE),
        merchant("Micromania", MerchantCategory.CULTURE),
        merchant("Gibert", MerchantCategory.CULTURE, "gibert joseph", "gibert jeune"),
        merchant("Le Furet du Nord", MerchantCategory.CULTURE, "furet du nord"),
        merchant("Nature & Découvertes", MerchantCategory.CULTURE, "nature et decouvertes"),
        merchant("Chèque Lire", MerchantCategory.CULTURE, "cheque lire"),
        merchant("Chèque Culture", MerchantCategory.CULTURE, "cheque culture"),

        // Électronique
        merchant("Darty", MerchantCategory.ELECTRONICS),
        merchant("Boulanger", MerchantCategory.ELECTRONICS),
        merchant("LDLC", MerchantCategory.ELECTRONICS),
        merchant("Apple Store", MerchantCategory.ELECTRONICS, "apple"),

        // Mode
        merchant("Zara", MerchantCategory.FASHION),
        merchant("H&M", MerchantCategory.FASHION, "h et m", "hm"),
        merchant("Kiabi", MerchantCategory.FASHION),
        merchant("Celio", MerchantCategory.FASHION),
        merchant("Jules", MerchantCategory.FASHION),
        merchant("Promod", MerchantCategory.FASHION),
        merchant("Uniqlo", MerchantCategory.FASHION),
        merchant("Galeries Lafayette", MerchantCategory.FASHION, "galeries lafayette"),
        merchant("Printemps", MerchantCategory.FASHION),
        merchant("Courir", MerchantCategory.FASHION),
        merchant("Foot Locker", MerchantCategory.FASHION),
        merchant("JD Sports", MerchantCategory.FASHION),

        // Sport
        merchant("Decathlon", MerchantCategory.SPORT, "decathlon"),
        merchant("Intersport", MerchantCategory.SPORT),
        merchant("Go Sport", MerchantCategory.SPORT),
        merchant("Nike", MerchantCategory.SPORT),
        merchant("Adidas", MerchantCategory.SPORT),

        // Maison et bricolage
        merchant("IKEA", MerchantCategory.HOME, "ikea"),
        merchant("Leroy Merlin", MerchantCategory.HOME),
        merchant("Castorama", MerchantCategory.HOME),
        merchant("Bricomarché", MerchantCategory.HOME, "bricomarche", "brico marche"),
        merchant("Bricorama", MerchantCategory.HOME),
        merchant("Brico Dépôt", MerchantCategory.HOME, "brico depot"),
        merchant("But", MerchantCategory.HOME, "but.fr"),
        merchant("Conforama", MerchantCategory.HOME),
        merchant("Maisons du Monde", MerchantCategory.HOME, "maisons du monde"),
        merchant("Alinéa", MerchantCategory.HOME, "alinea"),
        merchant("Truffaut", MerchantCategory.HOME),
        merchant("Jardiland", MerchantCategory.HOME),

        // Beauté
        merchant("Sephora", MerchantCategory.BEAUTY),
        merchant("Nocibé", MerchantCategory.BEAUTY, "nocibe"),
        merchant("Marionnaud", MerchantCategory.BEAUTY),
        merchant("Yves Rocher", MerchantCategory.BEAUTY),
        merchant("L'Occitane", MerchantCategory.BEAUTY, "l'occitane en provence", "occitane"),
        merchant("The Body Shop", MerchantCategory.BEAUTY),

        // Restauration
        merchant("McDonald's", MerchantCategory.RESTAURANT, "mcdonald's", "mcdonalds", "mcdo"),
        merchant("Burger King", MerchantCategory.RESTAURANT),
        merchant("KFC", MerchantCategory.RESTAURANT),
        merchant("Starbucks", MerchantCategory.RESTAURANT),
        merchant("Flunch", MerchantCategory.RESTAURANT),
        merchant("Buffalo Grill", MerchantCategory.RESTAURANT),
        merchant("Courtepaille", MerchantCategory.RESTAURANT),
        merchant("La Boucherie", MerchantCategory.RESTAURANT),
        merchant("Subway", MerchantCategory.RESTAURANT),
        merchant("Domino's Pizza", MerchantCategory.RESTAURANT, "domino's", "dominos pizza"),
        merchant("Pizza Hut", MerchantCategory.RESTAURANT),

        // Voyage
        merchant("SNCF", MerchantCategory.TRAVEL, "sncf connect", "ouigo"),
        merchant("Air France", MerchantCategory.TRAVEL),
        merchant("Center Parcs", MerchantCategory.TRAVEL),
        merchant("Accor", MerchantCategory.TRAVEL, "ibis", "novotel", "mercure"),

        // En ligne
        merchant("Amazon", MerchantCategory.ONLINE, "amazon.fr"),
        merchant("Cdiscount", MerchantCategory.ONLINE),
        merchant("Rakuten", MerchantCategory.ONLINE),
        merchant("Veepee", MerchantCategory.ONLINE),
        merchant("Zalando", MerchantCategory.ONLINE),
        merchant("Asos", MerchantCategory.ONLINE),
        merchant("Spotify", MerchantCategory.ONLINE),
        merchant("Netflix", MerchantCategory.ONLINE),
        merchant("Google Play", MerchantCategory.ONLINE),
        merchant("PlayStation Store", MerchantCategory.ONLINE, "playstation"),
        merchant("Nintendo eShop", MerchantCategory.ONLINE, "nintendo"),
        merchant("Xbox", MerchantCategory.ONLINE),
        merchant("Steam", MerchantCategory.ONLINE),

        // Multi-enseignes
        merchant("Illicado", MerchantCategory.MULTI_BRAND),
        merchant("Kadéos", MerchantCategory.MULTI_BRAND, "kadeos", "ticket kadeos"),
        merchant("Cadhoc", MerchantCategory.MULTI_BRAND, "upcadhoc", "up cadhoc"),
        merchant("Tir Groupé", MerchantCategory.MULTI_BRAND, "tir groupe"),
        merchant("Wedoogift", MerchantCategory.MULTI_BRAND, "glady"),
        merchant("Swile", MerchantCategory.MULTI_BRAND),
        merchant("Edenred", MerchantCategory.MULTI_BRAND, "ticket restaurant"),
        merchant("Sodexo", MerchantCategory.MULTI_BRAND, "pass restaurant"),
    )

    /** Index alias normalisé -> enseigne, trié du plus long au plus court. */
    val aliasIndex: List<Pair<String, KnownMerchant>> =
        merchants
            .flatMap { m -> m.aliases.map { it to m } }
            .sortedByDescending { it.first.length }
}

/**
 * Reconnaissance de l'enseigne dans un texte.
 *
 * L'alias le plus long gagne : sans cela, « Carrefour City » serait reconnu
 * comme « Carrefour », et « Nature & Découvertes » comme rien du tout.
 */
object MerchantMatcher {

    fun match(normalizedText: String): KnownMerchant? =
        MerchantDictionary.aliasIndex.firstOrNull { (alias, _) ->
            containsAsWord(normalizedText, alias)
        }?.second

    /**
     * Correspondance sur frontière de mot : évite que « but » soit reconnu dans
     * « début » ou « attribut ».
     */
    private fun containsAsWord(haystack: String, needle: String): Boolean {
        if (needle.isEmpty()) return false
        var from = 0
        while (true) {
            val index = haystack.indexOf(needle, from)
            if (index < 0) return false
            val before = haystack.getOrNull(index - 1)
            val after = haystack.getOrNull(index + needle.length)
            if (!isWordChar(before) && !isWordChar(after)) return true
            from = index + 1
        }
    }

    private fun isWordChar(c: Char?): Boolean = c != null && (c.isLetterOrDigit())
}
