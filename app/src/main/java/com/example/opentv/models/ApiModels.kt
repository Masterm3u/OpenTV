package com.example.opentv.models

import com.google.gson.annotations.SerializedName

// Modèle pour la réponse EPG (Live)
data class EpgResponse(
    @SerializedName("epg_listings")
    val epgListings: List<EpgListingItem>?
)

data class EpgListingItem(
    @SerializedName("id") val id: String?,
    @SerializedName("epg_id") val epgId: String?,
    @SerializedName("title") val title: String?, // En Base64 souvent
    @SerializedName("lang") val lang: String?,
    @SerializedName("start") val start: String?, // Format "2023-10-27 14:00:00"
    @SerializedName("end") val end: String?,
    @SerializedName("description") val description: String?,
    @SerializedName("channel_id") val channelId: String?,
    @SerializedName("start_timestamp") val startTimestamp: Long?,
    @SerializedName("stop_timestamp") val stopTimestamp: Long?
)

// Modèle pour les infos VOD / Séries
data class VodInfoResponse(
    @SerializedName("info")
    val info: VodInfoData?
)

data class VodInfoData(
    @SerializedName("name") val name: String?,
    @SerializedName("plot") val plot: String?,
    @SerializedName("cast") val cast: String?,
    @SerializedName("director") val director: String?,
    @SerializedName("genre") val genre: String?,
    @SerializedName("releaseDate") val releaseDate: String?,
    @SerializedName("rating") val rating: String?,
    @SerializedName("movie_image") val movieIcon: String?
)