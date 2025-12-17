package com.example.opentv

data class XtreamConfig(
    val baseUrl: String,
    val username: String,
    val password: String
) {
    // Nettoie l'URL pour éviter les doubles slashs
    private val cleanUrl = if (baseUrl.endsWith("/")) baseUrl.dropLast(1) else baseUrl

    // Génère l'URL pour récupérer les CATÉGORIES (Groupes)
    fun getCategoriesUrl(action: String): String {
        // action peut être: "get_live_categories", "get_vod_categories", "get_series_categories"
        return "$cleanUrl/player_api.php?username=$username&password=$password&action=$action"
    }

    // Génère l'URL pour récupérer les FLUX (Chaînes/Films) d'une catégorie spécifique
    fun getStreamsUrl(action: String, categoryId: String): String {
        // action: "get_live_streams", "get_vod_streams", "get_series"
        return "$cleanUrl/player_api.php?username=$username&password=$password&action=$action&category_id=$categoryId"
    }

    // Génère l'URL pour récupérer l'EPG court d'une chaine (limit=4 pour avoir le programme suivant)
    fun getShortEpgUrl(streamId: String): String {
        return "$cleanUrl/player_api.php?username=$username&password=$password&action=get_short_epg&stream_id=$streamId&limit=4"
    }

    // Génère l'URL pour récupérer les infos d'un FILM
    fun getVodInfoUrl(vodId: String): String {
        return "$cleanUrl/player_api.php?username=$username&password=$password&action=get_vod_info&vod_id=$vodId"
    }

    // Génère l'URL pour récupérer les infos d'une SÉRIE
    fun getSeriesInfoUrl(seriesId: String): String {
        return "$cleanUrl/player_api.php?username=$username&password=$password&action=get_series_info&series_id=$seriesId"
    }
}