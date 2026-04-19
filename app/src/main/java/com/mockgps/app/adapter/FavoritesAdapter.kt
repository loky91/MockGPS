package com.mockgps.app.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mockgps.app.R
import com.mockgps.app.data.FavoriteLocation

class FavoritesAdapter(
    private var favorites: List<FavoriteLocation>,
    private val onFavoriteClick: (FavoriteLocation) -> Unit,
    private val onFavoriteDelete: (FavoriteLocation) -> Unit
) : RecyclerView.Adapter<FavoritesAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val nameText: TextView = view.findViewById(R.id.favName)
        val coordsText: TextView = view.findViewById(R.id.favCoords)
        val btnDelete: ImageButton = view.findViewById(R.id.btnDelete)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_favorite, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val favorite = favorites[position]
        holder.nameText.text = favorite.name
        holder.coordsText.text = "%.6f, %.6f".format(favorite.latitude, favorite.longitude)
        holder.itemView.setOnClickListener { onFavoriteClick(favorite) }
        holder.btnDelete.setOnClickListener { onFavoriteDelete(favorite) }
    }

    override fun getItemCount() = favorites.size

    fun updateData(newFavorites: List<FavoriteLocation>) {
        favorites = newFavorites
        notifyDataSetChanged()
    }
}