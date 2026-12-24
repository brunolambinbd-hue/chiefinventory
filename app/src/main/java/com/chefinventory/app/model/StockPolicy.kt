package com.chefinventory.app.model

/**
 * Politiques de réassort du stock pour les ingrédients du garde-manger.
 */
object StockPolicy {
    /** Ingrédient de base à garder en permanence en stock (déclenche des alertes de réassort). */
    const val PERMANENT: String = "PERMANENT"

    /** Ingrédient acheté uniquement sur commande pour une recette spécifique (sans réassort automatique). */
    const val ON_DEMAND: String = "ON_DEMAND"

    /** Ingrédient issu du jardin / récolte maison (suivi de disponibilité uniquement, sans notion de réassort ni d'achat). */
    const val GARDEN: String = "GARDEN"

    /**
     * Indique si la politique de stock [policy] active la gestion de réassort (seuil minimum, pack d'achat et liste de courses).
     */
    fun requiresRestockPolicy(policy: String?): Boolean {
        return policy.equals(PERMANENT, ignoreCase = true)
    }

    /**
     * Indique si [policy] correspond à l'une des valeurs reconnues de [StockPolicy].
     */
    fun isValid(policy: String?): Boolean {
        if (policy == null) {
            return false
        }
        val clean = policy.trim().uppercase()
        return clean == PERMANENT || clean == ON_DEMAND || clean == GARDEN
    }
}
