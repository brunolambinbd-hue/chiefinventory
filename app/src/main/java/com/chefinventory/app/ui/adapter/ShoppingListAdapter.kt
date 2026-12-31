package com.chefinventory.app.ui.adapter

import android.content.Context
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.chefinventory.app.R
import com.chefinventory.app.data.CheckedShoppingEntry
import com.chefinventory.app.databinding.ItemShoppingListBinding
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.model.effectiveMinThreshold
import com.chefinventory.app.model.effectivePackSize
import com.chefinventory.app.model.effectiveQuantity
import com.chefinventory.app.ui.viewmodel.ShoppingListViewModel
import com.chefinventory.app.utils.RecipeShoppingBeautifier

/**
 * Adaptateur de la liste de réassort et de courses pour les ingrédients du garde-manger ([Ingredient]).
 *
 * Responsabilités :
 * - Calculer et afficher la quantité et le nombre de packs à acheter (`REQ-4.5.1.1`).
 * - Présenter une ligne compacte et lisible (`"6 L — Lait demi-écrémé"`, `REQ-4.5.1.2`) avec badge Bio,
 *   informations complémentaires, catégorie, miniature photo et lien cliquable sur le nom de l'ingrédient.
 * - Gérer l'état coché/barré en session d'achat et l'auto-réassort lors de la mise en caddie (`REQ-4.5.1.3`).
 *
 * @property onPhotoClick Callback optionnel invoqué lors du clic sur la miniature photo de l'article.
 * @property onIngredientClick Callback optionnel invoqué lors du clic sur le nom de l'ingrédient.
 * @property onItemBoughtChanged Callback invoqué lorsque la case d'achat d'un article est cochée ou décochée.
 */
class ShoppingListAdapter(
    private val onPhotoClick: ((Ingredient) -> Unit)? = null,
    private val onIngredientClick: ((Ingredient) -> Unit)? = null,
    private val onItemBoughtChanged: (Ingredient, Boolean) -> Unit
) : ListAdapter<Ingredient, ShoppingListAdapter.ViewHolder>(DiffCallback) {

    private var checkedEntries: Map<Long, CheckedShoppingEntry> = emptyMap()

    /**
     * Met à jour les entrées cochées durant la session de courses courante et ne rafraîchit que
     * les lignes dont l'état visuel (coché/quantité figée) a changé.
     *
     * @param entries Map associant chaque identifiant d'ingrédient à son [CheckedShoppingEntry] de session.
     */
    fun setCheckedEntries(entries: Map<Long, CheckedShoppingEntry>) {
        val previous = checkedEntries
        checkedEntries = entries
        currentList.forEachIndexed { index, item ->
            if (previous[item.id] != entries[item.id]) {
                notifyItemChanged(index)
            }
        }
    }

    /**
     * ViewHolder portant le binding d'une carte d'article de la liste de courses.
     *
     * @property binding Binding de la vue `item_shopping_list.xml`.
     */
    class ViewHolder(val binding: ItemShoppingListBinding) : RecyclerView.ViewHolder(binding.root)

    /**
     * Gonfle le layout `item_shopping_list.xml` et instancie son [ViewHolder].
     *
     * @param parent Conteneur parent du RecyclerView.
     * @param viewType Type de vue (unique dans cet adaptateur).
     * @return Le [ViewHolder] prêt à être lié.
     */
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemShoppingListBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    /**
     * Lie un [Ingredient] à sa carte de liste de courses : quantités/packs à acheter, badge Bio,
     * informations complémentaires, catégorie, style barré/grisé si acheté, photo et interactions.
     *
     * @param holder ViewHolder cible à remplir.
     * @param position Position de l'ingrédient dans la liste courante.
     */
    @Suppress("SetTextI18n")
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val ingredient = getItem(position)
        val binding = holder.binding
        val context = binding.root.context

        val currentQty = ingredient.effectiveQuantity
        val targetThreshold = ingredient.effectiveMinThreshold
        val packSize = ingredient.effectivePackSize

        val checkedEntry = checkedEntries[ingredient.id]
        val numPacks: Int
        val qtyToBuy: Double
        if (checkedEntry != null) {
            numPacks = checkedEntry.boughtNumPacksToDisplay
            qtyToBuy = checkedEntry.boughtQuantityToDisplay
        } else {
            val netMissing = calculateNetMissing(currentQty, targetThreshold)
            numPacks = kotlin.math.ceil(netMissing / packSize).toInt().coerceAtLeast(1)
            qtyToBuy = numPacks * packSize
        }

        binding.tvQuantityToBuy.text = formatQuantityWithUnit(context, qtyToBuy, ingredient.unit)
        binding.tvQuantityToBuy.visibility = View.VISIBLE

        val packInfoStr = formatPackInfo(packSize, numPacks)
        binding.tvItemName.text = context.getString(R.string.shopping_item_name_format, ingredient.name, packInfoStr)

        if (ingredient.isOrganic) {
            binding.tvOrganicBadge.text = context.getString(R.string.badge_organic)
            binding.tvOrganicBadge.visibility = View.VISIBLE
        } else {
            binding.tvOrganicBadge.visibility = View.GONE
        }

        val rawSupplemental = ingredient.supplementalInfo
        val supplemental = if (rawSupplemental != null) {
            rawSupplemental.trim().ifEmpty { null }
        } else {
            null
        }
        if (supplemental != null) {
            binding.tvSupplementalInfo.text = supplemental
            binding.tvSupplementalInfo.visibility = View.VISIBLE
        } else {
            binding.tvSupplementalInfo.text = ""
            binding.tvSupplementalInfo.visibility = View.GONE
        }

        val categoryStr = if (!ingredient.category.isNullOrBlank()) {
            ingredient.category
        } else {
            context.getString(R.string.shopping_default_category)
        }
        binding.tvCategoryAndLocation.text = categoryStr

        val isBought = checkedEntry != null || isItemBought(currentQty, targetThreshold)
        binding.cbBought.setOnCheckedChangeListener(null)
        binding.cbBought.isChecked = isBought

        if (isBought) {
            binding.tvQuantityToBuy.paintFlags = binding.tvQuantityToBuy.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.tvItemName.paintFlags = binding.tvItemName.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.tvSupplementalInfo.paintFlags = binding.tvSupplementalInfo.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.cardShoppingItem.alpha = BOUGHT_CARD_ALPHA
        } else {
            binding.tvQuantityToBuy.paintFlags = binding.tvQuantityToBuy.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.tvItemName.paintFlags = binding.tvItemName.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.tvSupplementalInfo.paintFlags = binding.tvSupplementalInfo.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.cardShoppingItem.alpha = ACTIVE_CARD_ALPHA
        }

        binding.cbBought.setOnCheckedChangeListener { _, isChecked ->
            onItemBoughtChanged(ingredient, isChecked)
        }

        binding.cardShoppingItem.setOnClickListener {
            binding.cbBought.isChecked = !binding.cbBought.isChecked
        }

        if (onIngredientClick != null) {
            binding.tvItemName.isClickable = true
            binding.tvItemName.setOnClickListener {
                onIngredientClick.invoke(ingredient)
            }
        } else {
            binding.tvItemName.setOnClickListener(null)
            binding.tvItemName.isClickable = false
        }

        val rawPhotoUri = ingredient.imageUri
        val photoUri = if (!rawPhotoUri.isNullOrBlank()) {
            rawPhotoUri
        } else {
            null
        }
        if (photoUri != null) {
            binding.ivItemPhoto.visibility = View.VISIBLE
            binding.ivItemPhoto.load(photoUri)
            binding.ivItemPhoto.setOnClickListener {
                onPhotoClick?.invoke(ingredient)
            }
        } else {
            binding.ivItemPhoto.setImageDrawable(null)
            binding.ivItemPhoto.visibility = View.GONE
            binding.ivItemPhoto.setOnClickListener(null)
        }
    }

    /**
     * Comparateur DiffUtil identifiant les ingrédients par leur identifiant unique Room
     * et comparant l'intégralité de leurs propriétés.
     */
    object DiffCallback : DiffUtil.ItemCallback<Ingredient>() {
        override fun areItemsTheSame(oldItem: Ingredient, newItem: Ingredient): Boolean = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Ingredient, newItem: Ingredient): Boolean = oldItem == newItem
    }

    companion object {
        /** Opacité appliquée à une carte d'article encore à acheter. */
        const val ACTIVE_CARD_ALPHA: Float = 1.0f

        /** Opacité réduite appliquée à une carte d'article déjà coché/acheté. */
        const val BOUGHT_CARD_ALPHA: Float = 0.55f

        /**
         * Détermine si l'article est considéré comme déjà acheté/reconstitué :
         * stock strictement positif et ayant atteint ou dépassé le seuil minimum cible
         * (évite qu'un article en Stock Faible avec `0 < qty < minThreshold` ou à `0` n'arrive déjà coché).
         *
         * @param currentQty Quantité actuellement en stock.
         * @param targetThreshold Seuil minimal souhaité configuré pour l'article.
         * @return `true` si le stock courant est strictement positif et `>= targetThreshold` (borné à `>= 0.0`).
         */
        fun isItemBought(currentQty: Double, targetThreshold: Double): Boolean {
            return currentQty > 0.0 && currentQty >= targetThreshold.coerceAtLeast(0.0)
        }

        /**
         * Calcule le manque net à combler pour atteindre le seuil cible de réassort.
         * Retourne `1.0` par défaut lorsque le stock courant est déjà supérieur ou égal au seuil.
         *
         * @param currentQty Quantité actuellement en stock.
         * @param targetThreshold Seuil minimal d'alerte cible.
         * @return Quantité nette manquante (`> 0.0`).
         */
        fun calculateNetMissing(currentQty: Double, targetThreshold: Double): Double {
            return if (targetThreshold > currentQty) {
                targetThreshold - currentQty
            } else {
                1.0
            }
        }

        /**
         * Formate le suffixe descriptif du conditionnement en packs (ex. `" (2 packs de 6)"`),
         * ou retourne une chaîne vide lorsque l'article s'achète à l'unité (`packSize <= 1.0`).
         *
         * @param packSize Taille unitaire d'un pack d'achat.
         * @param numPacks Nombre de packs à acheter.
         * @return Le suffixe formaté précédé d'un espace, ou `""` si aucun pack n'est applicable.
         */
        fun formatPackInfo(packSize: Double, numPacks: Int): String {
            if (packSize <= 1.0) {
                return ""
            }

            val plural = if (numPacks > 1) {
                "s"
            } else {
                ""
            }

            val formattedPackSize = IngredientAdapter.formatDoubleValue(packSize)
            return " ($numPacks pack$plural de $formattedPackSize)"
        }

        /**
         * Formate une quantité et son unité éventuelle de façon homogène entre la liste de courses
         * et l'aperçu de la page d'accueil (ex. `"6 L"`, `"250 g"`, `"2"`, `"pincée"`, ou `""`).
         *
         * @param context Contexte Android pour résoudre les ressources de formatage.
         * @param quantity Quantité numérique à acheter, ou `null` si non spécifiée.
         * @param unit Unité culinaire associée, ou `null`/vide si libre.
         * @return La chaîne formatée prête à l'affichage.
         */
        fun formatQuantityWithUnit(context: Context, quantity: Double?, unit: String?): String {
            val cleanUnit = if (!unit.isNullOrBlank()) {
                unit.trim()
            } else {
                ""
            }
            if (quantity != null && quantity > 0.0) {
                val formattedQty = IngredientAdapter.formatDoubleValue(quantity)
                val unitSuffix = if (cleanUnit.isNotEmpty()) {
                    " $cleanUnit"
                } else {
                    ""
                }
                return context.getString(R.string.quantity_unit_format, formattedQty, unitSuffix)
            }
            return cleanUnit
        }

        /**
         * Formate une ligne d'aperçu d'un ingrédient en rupture de stock pour la carte Liste de courses
         * de l'écran d'accueil en réutilisant le calcul d'achat et le formatage quantité/unité.
         *
         * @param context Contexte Android pour résoudre les ressources de formatage.
         * @param ingredient L'ingrédient du garde-manger en rupture ou stock faible.
         * @return La ligne d'aperçu formatée (ex. `"• 6 L — Lait demi-écrémé"`).
         */
        fun formatStockPreviewLine(context: Context, ingredient: Ingredient): String {
            val (_, qtyToBuy) = ShoppingListViewModel.calculateShoppingPurchase(ingredient)
            val qtyWithUnit = formatQuantityWithUnit(context, qtyToBuy, ingredient.unit)
            return context.getString(R.string.main_card_shopping_preview_with_qty, qtyWithUnit, ingredient.name)
        }

        /**
         * Formate une ligne d'aperçu d'un ingrédient manquant de recette pour la carte Liste de courses
         * de l'écran d'accueil en incluant sa quantité et son unité lorsqu'elles sont renseignées.
         *
         * @param context Contexte Android pour résoudre les ressources de formatage.
         * @param item L'article manquant issu d'une recette.
         * @return La ligne d'aperçu formatée (ex. `"• 250 g — Ricotta (Lasagnes)"`).
         */
        fun formatRecipePreviewLine(context: Context, item: RecipeShoppingItem): String {
            val cleaned = RecipeShoppingBeautifier.beautify(context, item)
            val qtyWithUnit = formatQuantityWithUnit(context, cleaned.quantity, cleaned.unit)
            return if (qtyWithUnit.isNotEmpty()) {
                context.getString(
                    R.string.main_card_shopping_preview_recipe_with_qty,
                    qtyWithUnit,
                    cleaned.ingredientName,
                    cleaned.recipeTitle
                )
            } else {
                context.getString(
                    R.string.main_card_shopping_preview_recipe_name_only,
                    cleaned.ingredientName,
                    cleaned.recipeTitle
                )
            }
        }
    }
}
