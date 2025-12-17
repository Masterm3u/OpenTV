package com.example.opentv.api

import com.example.opentv.models.EpgResponse
import com.example.opentv.models.VodInfoResponse
import retrofit2.http.GET
import retrofit2.http.Query

interface XtreamApi {

    // Récupérer l'EPG court (Live)
    @GET("player_api.php")
    suspend fun getShortEpg(
        @Query("username") user: String,
        @Query("password") pass: String,
        @Query("action") action: String = "get_short_epg",
        @Query("stream_id") streamId: String,
        @Query("limit") limit: Int = 4
    ): EpgResponse

    // Récupérer les infos VOD (Films)
    @GET("player_api.php")
    suspend fun getVodInfo(
        @Query("username") user: String,
        @Query("password") pass: String,
        @Query("action") action: String = "get_vod_info",
        @Query("vod_id") vodId: String
    ): VodInfoResponse

    // Récupérer les infos Séries
    @GET("player_api.php")
    suspend fun getSeriesInfo(
        @Query("username") user: String,
        @Query("password") pass: String,
        @Query("action") action: String = "get_series_info",
        @Query("series_id") seriesId: String
    ): VodInfoResponse
}