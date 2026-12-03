package com.fishintuition.core.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tackle_items")
data class TackleItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val category: String, // "Soft Plastics", "Crankbaits & Plugs", "Jigs & Skirts", "Topwater", "Wire & Spinners", "Spoons & Blades", "Flies & Micro", "Terminal Rigs"
    val brand: String,
    val color: String,
    val weightOz: String,
    val targetSpeciesSummary: String, // Comma-separated or list of species keywords
    val bestWaterClarity: String, // "Any", "Clear", "Stained", "Murky / Muddy"
    val optimalDepthRange: String, // e.g. "0-2 ft", "3-8 ft", "8-18 ft", "Deep Bottom"
    val presentationStyle: String, // "Reaction / Power Cast", "Slow Finesse Drag", "Topwater Twitch", "Bottom Jig Thump", "Drift / Suspension"
    val notes: String = "",
    val inBox: Boolean = true,
    val isFavorite: Boolean = false
)
