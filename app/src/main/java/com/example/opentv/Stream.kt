package com.example.opentv

import org.json.JSONObject

data class EpgProgram(
    val title: String,
    val description: String, // Ajout du champ description
    val startTimestamp: Long,
    val endTimestamp: Long,
    val startTime: String, // HH:mm format
    val endTime: String
)

data class Stream(
    val streamId: String,
    val name: String,
    val iconUrl: String,
    val streamType: String, // "live" ou "movie" ou "series"
    
    // Champs EPG Actuel (Rétro-compatibilité affichage rapide)
    var epgTitle: String? = null,
    var epgDescription: String? = null, // Ajout description principale
    var epgStart: String? = null,
    var epgEnd: String? = null,
    
    var epgStartTimestamp: Long = 0,
    var epgEndTimestamp: Long = 0,
    
    // Champs EPG Suivant (Rétro-compatibilité / Fallback)
    var nextEpgTitle: String? = null,
    var nextEpgStart: String? = null,
    var nextEpgEnd: String? = null,
    
    var nextEpgStartTimestamp: Long = 0,
    var nextEpgEndTimestamp: Long = 0,
    
    // Liste complète des programmes pour la grille dynamique
    var fullEpgList: List<EpgProgram> = emptyList(),
    
    var epgLoaded: Boolean = false
) {
    companion object {
        fun fromJson(json: JSONObject, type: String): Stream {
            val id = if (json.has("stream_id")) json.optString("stream_id") else json.optString("series_id")
            val name = if (json.has("name")) json.optString("name") else json.optString("num") + " " + json.optString("name")
            val icon = json.optString("stream_icon")

            return Stream(id, name, icon, type)
        }
    }
}