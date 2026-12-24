package com.chefinventory.app.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.chefinventory.app.databinding.ItemLocationBinding
import com.chefinventory.app.ui.model.DisplayLocation

/**
 * Adaptateur RecyclerView affichant la hiérarchie des emplacements de stockage ([DisplayLocation])
 * avec indentation par profondeur, compteur d'articles associés et actions d'édition / navigation.
 *
 * @property onToggleExpand Callback invoqué lors du clic sur l'icône d'expansion d'un emplacement.
 * @property onEdit Callback invoqué lors du clic sur l'icône d'édition d'un emplacement.
 * @property onItemCountClick Callback invoqué lors du clic sur le nom ou le compteur d'articles d'un emplacement.
 */
class LocationAdapter(
    private val onToggleExpand: (Long) -> Unit,
    private val onEdit: (Long) -> Unit,
    private val onItemCountClick: (Long) -> Unit
) : ListAdapter<DisplayLocation, LocationAdapter.LocationViewHolder>(DiffCallback) {

    private var itemCounts: Map<Long, Int> = emptyMap()

    /**
     * Met à jour la table des compteurs d'articles par identifiant d'emplacement et rafraîchit
     * les lignes affichées.
     *
     * @param counts Map associant chaque identifiant d'emplacement au nombre d'articles qu'il contient.
     */
    @Suppress("NotifyDataSetChanged")
    fun setItemCounts(counts: Map<Long, Int>) {
        itemCounts = counts
        if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount)
        } else {
            notifyDataSetChanged()
        }
    }

    /**
     * Gonfle le layout d'une ligne d'emplacement et crée son [LocationViewHolder].
     *
     * @param parent Conteneur parent du RecyclerView.
     * @param viewType Type de vue (unique dans cet adaptateur).
     * @return Le [LocationViewHolder] prêt à être lié.
     */
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LocationViewHolder {
        val binding = ItemLocationBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return LocationViewHolder(binding)
    }

    /**
     * Lie les données d'un [DisplayLocation] et les écouteurs d'interactions au [LocationViewHolder].
     *
     * @param holder ViewHolder cible à remplir.
     * @param position Position de l'emplacement dans la liste courante.
     */
    override fun onBindViewHolder(holder: LocationViewHolder, position: Int) {
        val current = getItem(position)
        
        holder.binding.expandIcon.setOnClickListener {
            onToggleExpand(current.location.id)
        }

        val navigationClickListener = View.OnClickListener {
            onItemCountClick(current.location.id)
        }
        holder.binding.locationName.setOnClickListener(navigationClickListener)
        holder.binding.locationItemCount.setOnClickListener(navigationClickListener)

        holder.binding.editIcon.setOnClickListener { 
            onEdit(current.location.id)
        }

        holder.itemView.setOnClickListener(null)
        
        holder.bind(current, itemCounts[current.location.id])
    }

    /**
     * ViewHolder représentant une ligne d'emplacement dans la liste hiérarchique.
     *
     * @property binding Binding de la vue `item_location.xml`.
     */
    class LocationViewHolder(val binding: ItemLocationBinding) : RecyclerView.ViewHolder(binding.root) {

        /**
         * Remplit les vues de la ligne avec le nom, l'indentation proportionnelle à la profondeur,
         * l'indicateur d'enfant et le compteur d'articles éventuel.
         *
         * @param item Emplacement enrichi de sa profondeur hiérarchique.
         * @param count Nombre d'articles présents dans cet emplacement, ou `null` pour masquer le compteur.
         */
        fun bind(item: DisplayLocation, count: Int?) {
            binding.locationName.text = item.location.name

            binding.indentation.updateLayoutParams<ViewGroup.LayoutParams> { 
                width = item.depth * 50
            }

            binding.childIndicator.visibility = if (item.depth > 0) View.VISIBLE else View.GONE

            // For now, we don't have hasChildren in DisplayLocation. We can improve this later.
            binding.expandIcon.visibility = View.INVISIBLE

            if (count != null) {
                binding.locationItemCount.text = "($count)"
                binding.locationItemCount.visibility = View.VISIBLE
            } else {
                binding.locationItemCount.visibility = View.GONE
            }
        }
    }

    companion object {
        /**
         * Comparateur DiffUtil identifiant les emplacements par leur identifiant unique Room
         * et comparant l'intégralité de l'état [DisplayLocation].
         */
        val DiffCallback: DiffUtil.ItemCallback<DisplayLocation> = object : DiffUtil.ItemCallback<DisplayLocation>() {
            override fun areItemsTheSame(oldItem: DisplayLocation, newItem: DisplayLocation):
                    Boolean = oldItem.location.id == newItem.location.id

            override fun areContentsTheSame(oldItem: DisplayLocation, newItem: DisplayLocation):
                    Boolean = oldItem == newItem
        }
    }
}
