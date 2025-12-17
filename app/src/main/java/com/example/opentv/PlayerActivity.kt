package com.example.opentv

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import androidx.media3.exoplayer.upstream.DefaultHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.common.PlaybackException

class PlayerActivity : AppCompatActivity() {

    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var progressBar: ProgressBar

    private var streamUrl: String? = null
    private var streamMode: String? = null // LIVE, VOD, SERIES

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mettre en plein écran total
        window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_player)

        // Récupérer les infos envoyées par MainActivity
        streamUrl = intent.getStringExtra("STREAM_URL")
        streamMode = intent.getStringExtra("STREAM_MODE")

        playerView = findViewById(R.id.playerView)
        progressBar = findViewById(R.id.progressBar)

        // LOGIQUE D'INTERFACE : TV vs FILMS
        if (streamMode == "LIVE") {
            // En mode TV, on cache les contrôles (Barre de temps, pause, etc.)
            playerView.useController = false
        } else {
            // En mode FILM, on garde les contrôles (pour avancer/reculer)
            playerView.useController = true
            playerView.controllerShowTimeoutMs = 3000 // Se cache après 3 secondes
        }

        initializePlayer()
    }

    private fun initializePlayer() {
        if (streamUrl == null) return

        player = ExoPlayer.Builder(this).build()
        playerView.player = player

        // --- LA CORRECTION MAGIQUE POUR QUE LA VIDÉO DÉMARRE ---
        // Beaucoup de serveurs bloquent l'agent par défaut "ExoPlayer".
        // On va se faire passer pour un navigateur web standard.
        val userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true)

        // Création du média
        val mediaItem = MediaItem.fromUri(Uri.parse(streamUrl!!))
        val mediaSource = HlsMediaSource.Factory(dataSourceFactory)
            .createMediaSource(mediaItem)

        // Note: Si HLS échoue, ExoPlayer essaiera le format standard automatiquement si on lui donne juste le mediaItem
        // Mais pour IPTV, on force souvent le DataSourceFactory configuré

        player.setMediaSource(mediaSource)
        player.prepare()
        player.playWhenReady = true

        // Gestion des événements (Chargement, Erreurs)
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_BUFFERING) {
                    progressBar.visibility = View.VISIBLE
                } else {
                    progressBar.visibility = View.GONE
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                progressBar.visibility = View.GONE
                // Afficher l'erreur pour comprendre pourquoi ça ne marche pas (ex: 403 Forbidden, 404 Not Found)
                Toast.makeText(this@PlayerActivity, "Erreur : ${error.message}", Toast.LENGTH_LONG).show()

                // Si l'erreur est grave, on peut fermer après quelques secondes
                // finish()
            }
        })
    }

    override fun onStop() {
        super.onStop()
        if (::player.isInitialized) {
            player.release()
        }
    }
}