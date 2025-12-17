package com.example.opentv

import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.opentv.api.XtreamApi
import com.example.opentv.models.EpgListingItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException
import retrofit2.Retrofit
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject

// État de l'UI pour l'EPG
sealed class EpgUiState {
    object Idle : EpgUiState() // Rien ne se passe
    data class Success(val stream: Stream, val position: Int) : EpgUiState() // Données chargées
    data class Error(val message: String) : EpgUiState() // Nouvelle erreur visible
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val retrofitBuilder: Retrofit.Builder
) : ViewModel() {

    // --- StateFlow (Source de vérité) ---
    private val _epgState = MutableStateFlow<EpgUiState>(EpgUiState.Idle)
    val epgState: StateFlow<EpgUiState> = _epgState.asStateFlow()

    // --- Rétrofit Dynamique ---
    private var api: XtreamApi? = null
    private var currentBaseUrl: String? = null

    private fun getApi(baseUrl: String): XtreamApi {
        // 1. Nettoyage et sécurisation de l'URL
        var cleanUrl = baseUrl.trim()
        
        // Ajout du protocole si manquant
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            cleanUrl = "http://$cleanUrl" // Par défaut http pour IPTV
        }
        
        // Ajout du slash final si manquant
        if (!cleanUrl.endsWith("/")) {
            cleanUrl = "$cleanUrl/"
        }
        
        if (api == null || currentBaseUrl != cleanUrl) {
            try {
                val retrofit = retrofitBuilder
                    .baseUrl(cleanUrl)
                    .build()
                
                api = retrofit.create(XtreamApi::class.java)
                currentBaseUrl = cleanUrl
            } catch (e: Exception) {
                // Si l'URL est invalide
                e.printStackTrace()
                throw e
            }
        }
        return api!!
    }

    // Fonction pour charger les infos (Plus de callback ici !)
    fun loadStreamInfo(config: XtreamConfig, stream: Stream, currentMode: String, position: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val apiService = getApi(config.baseUrl)
                
                if (currentMode == "LIVE") {
                    val response = apiService.getShortEpg(
                        user = config.username,
                        pass = config.password,
                        streamId = stream.streamId
                    )
                    
                    val listings = response.epgListings
                    if (!listings.isNullOrEmpty()) {
                        processLiveEpg(listings, stream)
                    } else {
                        stream.epgTitle = "Pas d'EPG"
                    }
                    
                } else if (currentMode == "VOD") {
                    val response = apiService.getVodInfo(
                        user = config.username,
                        pass = config.password,
                        vodId = stream.streamId
                    )
                    stream.epgTitle = response.info?.plot ?: "Pas de résumé."
                    
                } else if (currentMode == "SERIES") {
                    val response = apiService.getSeriesInfo(
                        user = config.username,
                        pass = config.password,
                        seriesId = stream.streamId
                    )
                    stream.epgTitle = response.info?.plot ?: "Pas de résumé."
                }

                stream.epgLoaded = true
                
                // On émet le nouvel état (Succès)
                _epgState.value = EpgUiState.Success(stream, position)
                
            } catch (e: Exception) {
                e.printStackTrace()
                
                // Gestion spécifique erreur 429 (Too Many Requests)
                if (e is HttpException && e.code() == 429) {
                    // On ne marque PAS comme chargé pour permettre un nouvel essai plus tard
                    stream.epgLoaded = false 
                    // On peut attendre un peu ou juste ignorer silencieusement pour ne pas spammer l'utilisateur
                    _epgState.value = EpgUiState.Error("Serveur saturé (429). Réessayez plus tard.")
                } else {
                    // Autres erreurs
                    stream.epgLoaded = true // On marque chargé pour éviter la boucle infinie sur une erreur permanente
                    _epgState.value = EpgUiState.Error("Erreur EPG (${stream.name}): ${e.message}")
                }
            }
        }
    }

    private fun processLiveEpg(listings: List<EpgListingItem>, stream: Stream) {
        val fullList = mutableListOf<EpgProgram>()
        
        // Formats compatibles API < 26
        val inputFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        // IMPORTANT : On définit le fuseau horaire d'entrée sur UTC pour corriger le décalage
        inputFormat.timeZone = TimeZone.getTimeZone("UTC")
        
        val outputFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        // Le fuseau de sortie reste celui du système (Local) par défaut
        outputFormat.timeZone = TimeZone.getDefault()

        // 1. Programme Actuel
        val currentProg = listings[0]
        stream.epgTitle = decodeTitle(currentProg.title)
        stream.epgDescription = decodeTitle(currentProg.description) // Ajout description
        stream.epgStart = formatToLocalTime(currentProg.start, inputFormat, outputFormat)
        stream.epgEnd = formatToLocalTime(currentProg.end, inputFormat, outputFormat)
        stream.epgStartTimestamp = parseTimestamp(currentProg.start, inputFormat)
        stream.epgEndTimestamp = parseTimestamp(currentProg.end, inputFormat)
        
        // 2. Programme Suivant
        if (listings.size > 1) {
            val nextProg = listings[1]
            stream.nextEpgTitle = decodeTitle(nextProg.title)
            stream.nextEpgStart = formatToLocalTime(nextProg.start, inputFormat, outputFormat)
            stream.nextEpgEnd = formatToLocalTime(nextProg.end, inputFormat, outputFormat)
            stream.nextEpgStartTimestamp = parseTimestamp(nextProg.start, inputFormat)
            stream.nextEpgEndTimestamp = parseTimestamp(nextProg.end, inputFormat)
        } else {
            stream.nextEpgTitle = "Fin des programmes"
        }
        
        // 3. Liste Complète
        for (item in listings) {
            val pTitle = decodeTitle(item.title)
            val pDesc = decodeTitle(item.description) // Ajout description
            val pStartTs = parseTimestamp(item.start, inputFormat)
            val pEndTs = parseTimestamp(item.end, inputFormat)
            val pStartTime = formatToLocalTime(item.start, inputFormat, outputFormat)
            val pEndTime = formatToLocalTime(item.end, inputFormat, outputFormat)
            
            fullList.add(EpgProgram(pTitle, pDesc, pStartTs, pEndTs, pStartTime, pEndTime))
        }
        
        stream.fullEpgList = fullList
    }

    // --- Utilitaires ---

    private fun decodeTitle(base64: String?): String {
        if (base64.isNullOrEmpty()) return ""
        return try {
            String(Base64.decode(base64, Base64.DEFAULT))
        } catch (e: Exception) {
            base64
        }
    }

    private fun formatToLocalTime(dateStr: String?, inputFormat: SimpleDateFormat, outputFormat: SimpleDateFormat): String {
        if (dateStr.isNullOrEmpty()) return ""
        return try {
            val date = inputFormat.parse(dateStr)
            if (date != null) {
                // La conversion se fait automatiquement ici grâce aux TimeZones configurées sur les formats
                outputFormat.format(date)
            } else {
                if(dateStr.length >= 16) dateStr.substring(11, 16) else dateStr
            }
        } catch (e: Exception) {
            if(dateStr != null && dateStr.length >= 16) dateStr.substring(11, 16) else dateStr ?: ""
        }
    }
    
    private fun parseTimestamp(dateStr: String?, inputFormat: SimpleDateFormat): Long {
        if (dateStr.isNullOrEmpty()) return 0L
        return try {
            val date = inputFormat.parse(dateStr)
            date?.time ?: 0L
        } catch (e: Exception) {
            0L
        }
    }
}