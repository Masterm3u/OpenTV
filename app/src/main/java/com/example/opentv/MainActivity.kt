package com.example.opentv

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.opentv.databinding.ActivityMainBinding
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.upstream.DefaultHttpDataSource

import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.concurrent.thread

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()

    private var currentMode = "LIVE"
    private var currentConfig: XtreamConfig? = null
    private var currentCategoryId = ""

    private val loadHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var loadRunnable: Runnable? = null
    
    private val timeHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val timeRunnable = object : Runnable {
        override fun run() {
            updateTimelineHeader()
            timeHandler.postDelayed(this, 60000)
        }
    }

    private var currentStreams: List<Stream> = emptyList()
    private var currentPlayingStream: Stream? = null
    private var previousStream: Stream? = null
    private val historyList: MutableList<Stream> = mutableListOf()
    private var currentGroups: List<Category> = emptyList()

    private var player: ExoPlayer? = null
    private var isFullScreen = false

    private lateinit var channelsAdapter: ChannelsAdapter
    private lateinit var historyAdapter: HistoryAdapter
    private lateinit var groupsAdapter: GroupsAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        initViews()
        setupNavigationLogic()
        setupSettingsNavigation()
        setupBackPressLogic()
        setupObservers()

        initializePlayer()

        loadHistoryFromPrefs()
        loadPreviousChannelFromPrefs()

        checkFirstRunAndLoad()
        
        timeHandler.post(timeRunnable)
    }

    private fun setupObservers() {
        lifecycleScope.launch {
            viewModel.epgState.collectLatest { state ->
                when (state) {
                    is EpgUiState.Success -> {
                        val stream = state.stream
                        val position = state.position
                        
                        if (position != -1 && ::channelsAdapter.isInitialized) {
                            channelsAdapter.notifyItemChanged(position)
                        }
                        
                        if (binding.tvInfoTitle.text == stream.name) {
                            displayStreamInfo(stream)
                        }
                    }
                    is EpgUiState.Error -> {
                        // MODIF : On n'affiche pas les erreurs 429 pour ne pas spammer
                        if (!state.message.contains("429") && !state.message.contains("Serveur saturé")) {
                             Toast.makeText(this@MainActivity, state.message, Toast.LENGTH_LONG).show()
                        }
                    }
                    is EpgUiState.Idle -> {}
                }
            }
        }
    }

    private fun initViews() {
        binding.rvChannels.layoutManager = LinearLayoutManager(this)
        binding.rvGroups.layoutManager = LinearLayoutManager(this)
        
        channelsAdapter = ChannelsAdapter(
            streams = emptyList(),
            gridMode = false,
            onStreamSelected = { stream ->
                if (currentPlayingStream != null && currentPlayingStream!!.streamId == stream.streamId) {
                    setFullScreen(true)
                } else {
                    playStream(stream)
                }
            },
            onStreamFocused = { stream ->
                binding.tvInfoTitle.text = stream.name
                if (stream.epgLoaded && stream.epgTitle != null) {
                    displayStreamInfo(stream)
                } else {
                    binding.tvInfoDesc.text = "Chargement..."
                    requestStreamInfo(stream)
                }
            },
            onLoadEpg = { stream, position ->
                requestStreamInfo(stream, position)
            }
        )
        binding.rvChannels.adapter = channelsAdapter

        binding.rvHistory.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)

        historyAdapter = HistoryAdapter(
            streams = historyList,
            onStreamSelected = { stream ->
                if (currentPlayingStream != null && currentPlayingStream!!.streamId == stream.streamId) {
                    setFullScreen(true)
                    binding.historyContainer.visibility = View.GONE
                } else {
                    playStream(stream)
                }
            },
            onStreamLongPressed = { stream ->
                historyList.remove(stream)
                historyAdapter.updateHistory(historyList)
                saveHistoryToPrefs()
            }
        )
        binding.rvHistory.adapter = historyAdapter
        
        groupsAdapter = GroupsAdapter(
            groups = emptyList(),
            onGroupSelected = { category ->
                loadStreams(category.id)
                binding.rvChannels.requestFocus()
            },
            onGroupFocused = { category ->
                loadRunnable?.let { loadHandler.removeCallbacks(it) }
                loadRunnable = Runnable { loadStreams(category.id) }
                loadHandler.postDelayed(loadRunnable!!, 300)
            },
            onLeftPressed = { openSideMenu() }
        )
        binding.rvGroups.adapter = groupsAdapter
    }
    
    private fun updateTimelineHeader() {
        val container = binding.containerHeaderTimes
        container.removeAllViews()
        
        val startMillis = getGridStartTime()
        
        // Utilisation de Calendar et SimpleDateFormat au lieu de java.time (API 26+)
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = startMillis
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())

        val width30min = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 
            120f, 
            resources.displayMetrics
        ).toInt()

        for (i in 0 until 24) {
            val timeString = formatter.format(calendar.time)
            
            val blockLayout = LinearLayout(this)
            blockLayout.orientation = LinearLayout.HORIZONTAL
            blockLayout.layoutParams = LinearLayout.LayoutParams(width30min, LinearLayout.LayoutParams.MATCH_PARENT)
            
            val tv = TextView(this)
            tv.text = timeString
            tv.setTextColor(android.graphics.Color.parseColor("#AAAAAA"))
            tv.textSize = 12f
            tv.gravity = android.view.Gravity.CENTER_VERTICAL
            tv.setPadding(20, 0, 0, 0)
            
            val textParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT)
            textParams.weight = 1f
            tv.layoutParams = textParams
            blockLayout.addView(tv)
            
            val separator = View(this)
            separator.layoutParams = LinearLayout.LayoutParams(1, LinearLayout.LayoutParams.MATCH_PARENT)
            separator.setBackgroundColor(android.graphics.Color.parseColor("#333333"))
            blockLayout.addView(separator)
            
            container.addView(blockLayout)
            
            // Avancer de 30 minutes
            calendar.add(Calendar.MINUTE, 30)
        }
        
        if (::channelsAdapter.isInitialized) {
            channelsAdapter.gridStartTimeMillis = startMillis
            channelsAdapter.notifyDataSetChanged()
        }
    }
    
    private fun getGridStartTime(): Long {
        // Utilisation de Calendar compatible API < 26
        val calendar = Calendar.getInstance()
        val minute = calendar.get(Calendar.MINUTE)
        val roundedMinute = if (minute < 30) 0 else 30
        
        calendar.set(Calendar.MINUTE, roundedMinute)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        
        // Reculer de 30 minutes
        calendar.add(Calendar.MINUTE, -30)
        
        return calendar.timeInMillis
    }
    
    private fun requestStreamInfo(stream: Stream, position: Int = -1) {
        val config = currentConfig ?: return
        if (!stream.epgLoaded) viewModel.loadStreamInfo(config, stream, currentMode, position)
    }
    
    private fun displayStreamInfo(stream: Stream) {
        if (currentMode == "LIVE" && stream.epgTitle != null && stream.epgStart != null) {
            // Affichage complet : Heures : Titre \n Description
            val baseInfo = "${stream.epgStart} - ${stream.epgEnd} : ${stream.epgTitle}"
            if (!stream.epgDescription.isNullOrEmpty()) {
                binding.tvInfoDesc.text = "$baseInfo\n\n${stream.epgDescription}"
            } else {
                binding.tvInfoDesc.text = baseInfo
            }
        } else {
            binding.tvInfoDesc.text = stream.epgTitle ?: "Information indisponible"
        }
    }

    private fun loadCategories(config: XtreamConfig) {
        val action = if (currentMode == "LIVE") "get_live_categories" else if (currentMode == "VOD") "get_vod_categories" else "get_series_categories"
        val url = config.getCategoriesUrl(action)
        thread {
            try {
                val content = downloadContent(url)
                val jsonArray = JSONArray(content)
                val list = mutableListOf<Category>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    list.add(Category(obj.optString("category_id"), obj.optString("category_name")))
                }
                currentGroups = list
                runOnUiThread { groupsAdapter.updateGroups(list) }
            } catch (e: Exception) { runOnUiThread { Toast.makeText(this, "Erreur API", Toast.LENGTH_SHORT).show() } }
        }
    }

    private fun loadStreams(categoryId: String, scrollToStreamId: String? = null) {
        val config = currentConfig ?: return
        currentCategoryId = categoryId
        val action = if (currentMode == "LIVE") "get_live_streams" else if (currentMode == "VOD") "get_vod_streams" else "get_series"
        val url = config.getStreamsUrl(action, categoryId)
        thread {
            try {
                val content = downloadContent(url)
                val jsonArray = JSONArray(content)
                val list = mutableListOf<Stream>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    list.add(Stream.fromJson(obj, currentMode))
                }
                currentStreams = list
                runOnUiThread {
                    val isGrid = (currentMode != "LIVE")
                    channelsAdapter.updateStreams(list, isGrid)
                    if (scrollToStreamId != null) {
                        val index = list.indexOfFirst { it.streamId == scrollToStreamId }
                        if (index != -1) {
                            binding.rvChannels.layoutManager?.scrollToPosition(index)
                            binding.rvChannels.post { binding.rvChannels.findViewHolderForAdapterPosition(index)?.itemView?.requestFocus() }
                        }
                    }
                    if (list.isEmpty()) Toast.makeText(this, "Dossier vide.", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) { runOnUiThread { Toast.makeText(this, "Erreur Contenu", Toast.LENGTH_SHORT).show() } }
        }
    }

    private fun downloadContent(urlString: String): String {
        val url = URL(urlString)
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        val reader = BufferedReader(InputStreamReader(conn.inputStream, "UTF-8"))
        val content = StringBuilder()
        reader.use { var line = it.readLine(); while (line != null) { content.append(line); line = it.readLine() } }
        return content.toString()
    }

    private fun initializePlayer() {
        if (player == null) {
            player = ExoPlayer.Builder(this).build()
            binding.playerView.player = player
        }
    }

    private fun playStream(stream: Stream) {
        val config = currentConfig ?: return
        if (currentPlayingStream != null && currentPlayingStream!!.streamId != stream.streamId) {
            previousStream = currentPlayingStream; savePreviousChannelToPrefs()
        }
        currentPlayingStream = stream
        addToHistory(stream)
        val type = if (currentMode == "LIVE") "live" else "movie"
        val extension = if (currentMode == "LIVE") "ts" else stream.streamType
        val finalUrl = "${config.baseUrl}/$type/${config.username}/${config.password}/${stream.streamId}.$extension"
        val userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true)

        val mediaItem = MediaItem.fromUri(Uri.parse(finalUrl))
        val mediaSource = HlsMediaSource.Factory(dataSourceFactory)
            .createMediaSource(mediaItem)

        player?.setMediaSource(mediaSource)
        player?.prepare()
        player?.playWhenReady = true
        binding.tvInfoTitle.text = stream.name
        if (!stream.epgLoaded) requestStreamInfo(stream) else displayStreamInfo(stream)
    }

    private fun addToHistory(stream: Stream) {
        historyList.removeAll { it.streamId == stream.streamId }
        historyList.add(0, stream)
        if (historyList.size > 10) historyList.removeAt(historyList.size - 1)
        historyAdapter.updateHistory(historyList)
        saveHistoryToPrefs()
    }

    private fun saveHistoryToPrefs() {
        val prefs = getSharedPreferences("OpenTV_Prefs", Context.MODE_PRIVATE)
        val jsonArray = JSONArray()
        for (stream in historyList) {
            val obj = JSONObject()
            obj.put("stream_id", stream.streamId); obj.put("name", stream.name); obj.put("stream_icon", stream.iconUrl); obj.put("type", stream.streamType)
            jsonArray.put(obj)
        }
        prefs.edit().putString("HISTORY_LIST", jsonArray.toString()).apply()
    }

    private fun loadHistoryFromPrefs() {
        val prefs = getSharedPreferences("OpenTV_Prefs", Context.MODE_PRIVATE)
        val jsonString = prefs.getString("HISTORY_LIST", null)
        if (jsonString != null) {
            try {
                val jsonArray = JSONArray(jsonString)
                historyList.clear()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val s = Stream(obj.optString("stream_id"), obj.optString("name"), obj.optString("stream_icon"), obj.optString("type"))
                    historyList.add(s)
                }
                historyAdapter.updateHistory(historyList)
            } catch (e: Exception) { e.printStackTrace() }
        }
    }

    private fun savePreviousChannelToPrefs() {
        if (previousStream != null) {
            val prefs = getSharedPreferences("OpenTV_Prefs", Context.MODE_PRIVATE)
            val obj = JSONObject()
            obj.put("stream_id", previousStream!!.streamId); obj.put("name", previousStream!!.name); obj.put("stream_icon", previousStream!!.iconUrl); obj.put("type", previousStream!!.streamType)
            prefs.edit().putString("PREVIOUS_CHANNEL", obj.toString()).apply()
        }
    }

    private fun loadPreviousChannelFromPrefs() {
        val prefs = getSharedPreferences("OpenTV_Prefs", Context.MODE_PRIVATE)
        val jsonString = prefs.getString("PREVIOUS_CHANNEL", null)
        if (jsonString != null) {
            try {
                val obj = JSONObject(jsonString)
                previousStream = Stream(obj.optString("stream_id"), obj.optString("name"), obj.optString("stream_icon"), obj.optString("type"))
            } catch (e: Exception) { e.printStackTrace() }
        }
    }

    private fun checkFirstRunAndLoad() {
        val prefs = getSharedPreferences("OpenTV_Prefs", Context.MODE_PRIVATE)
        val url = prefs.getString("XTREAM_URL", "") ?: ""
        val user = prefs.getString("XTREAM_USER", "") ?: ""
        val pass = prefs.getString("XTREAM_PASS", "") ?: ""
        if (url.isNotEmpty() && user.isNotEmpty()) {
            currentConfig = XtreamConfig(url, user, pass)
            val lastId = prefs.getString("LAST_STREAM_ID", null)
            if (lastId != null) {
                val lastName = prefs.getString("LAST_STREAM_NAME", "Reprise...")
                val lastIcon = prefs.getString("LAST_STREAM_ICON", "")
                val lastType = prefs.getString("LAST_STREAM_TYPE", "ts")
                val streamToResume = Stream(lastId, lastName ?: "Reprise", lastIcon ?: "", lastType ?: "ts")
                playStream(streamToResume); setFullScreen(true)
                val lastCat = prefs.getString("LAST_CATEGORY_ID", null)
                if (lastCat != null) loadStreams(lastCat, scrollToStreamId = lastId)
            }
            loadCategories(currentConfig!!)
        } else {
            openSideMenu()
            Toast.makeText(this, "Bienvenue ! Configurez votre compte.", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveLastPlayed() {
        if (currentPlayingStream != null) {
            val prefs = getSharedPreferences("OpenTV_Prefs", Context.MODE_PRIVATE)
            prefs.edit().putString("LAST_STREAM_ID", currentPlayingStream!!.streamId).putString("LAST_STREAM_NAME", currentPlayingStream!!.name)
                .putString("LAST_STREAM_ICON", currentPlayingStream!!.iconUrl).putString("LAST_STREAM_TYPE", currentPlayingStream!!.streamType)
                .putString("LAST_STREAM_MODE", currentMode).putString("LAST_CATEGORY_ID", currentCategoryId).apply()
        }
    }

    private fun showXtreamDialog() {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Connexion Xtream Codes")
        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(50, 40, 50, 10)
        val inputUrl = EditText(this); inputUrl.hint = "URL (http://...)"; layout.addView(inputUrl)
        val inputUser = EditText(this); inputUser.hint = "Utilisateur"; layout.addView(inputUser)
        val inputPass = EditText(this); inputPass.hint = "Mot de passe"; layout.addView(inputPass)
        val prefs = getSharedPreferences("OpenTV_Prefs", Context.MODE_PRIVATE)
        inputUrl.setText(prefs.getString("XTREAM_URL", ""))
        inputUser.setText(prefs.getString("XTREAM_USER", ""))
        inputPass.setText(prefs.getString("XTREAM_PASS", ""))
        builder.setView(layout)
        builder.setPositiveButton("SE CONNECTER") { _, _ ->
            val url = inputUrl.text.toString().trim(); val user = inputUser.text.toString().trim(); val pass = inputPass.text.toString().trim()
            if (url.isNotEmpty() && user.isNotEmpty()) {
                val config = XtreamConfig(url, user, pass)
                saveConfig(config); currentConfig = config; changeMode("LIVE"); closeRightSettings(); closeSideMenu()
            }
        }
        builder.setNegativeButton("Annuler") { d, _ -> d.cancel() }
        builder.show()
    }

    private fun saveConfig(config: XtreamConfig) {
        val prefs = getSharedPreferences("OpenTV_Prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("XTREAM_URL", config.baseUrl).putString("XTREAM_USER", config.username).putString("XTREAM_PASS", config.password).apply()
    }
    
    private fun changeMode(mode: String) {
        currentMode = mode
        if (mode == "LIVE") {
            binding.rvChannels.layoutManager = LinearLayoutManager(this)
        } else {
            binding.rvChannels.layoutManager = GridLayoutManager(this, 6)
        }
        channelsAdapter.updateStreams(emptyList(), mode != "LIVE")
        if (currentConfig != null) loadCategories(currentConfig!!)
    }

    private fun setFullScreen(enable: Boolean) {
        isFullScreen = enable
        if (enable) {
            binding.mainContentArea.visibility = View.GONE
            binding.infoContainer.visibility = View.GONE
            binding.separator.visibility = View.GONE
            binding.sideMenuContainer.visibility = View.GONE
            binding.historyContainer.visibility = View.GONE
            binding.rightSettingsContainer.visibility = View.GONE
            binding.timelineRuler.visibility = View.GONE
            val params = binding.topPanelContainer.layoutParams
            params.height = ViewGroup.LayoutParams.MATCH_PARENT
            binding.topPanelContainer.layoutParams = params
            val playerParams = binding.playerView.layoutParams as LinearLayout.LayoutParams
            playerParams.weight = 1.0f
            binding.playerView.layoutParams = playerParams
            binding.playerView.useController = true
            binding.playerView.requestFocus()
        } else {
            binding.mainContentArea.visibility = View.VISIBLE
            binding.infoContainer.visibility = View.VISIBLE
            binding.separator.visibility = View.VISIBLE
            binding.historyContainer.visibility = View.GONE
            binding.timelineRuler.visibility = View.VISIBLE
            val params = binding.topPanelContainer.layoutParams
            val density = resources.displayMetrics.density
            params.height = (220 * density).toInt()
            binding.topPanelContainer.layoutParams = params
            val playerParams = binding.playerView.layoutParams as LinearLayout.LayoutParams
            playerParams.weight = 0.4f
            binding.playerView.layoutParams = playerParams
            binding.playerView.useController = false
            binding.rvChannels.requestFocus()
            // Correction du focus au retour du plein écran
            if (currentPlayingStream != null && currentStreams.isNotEmpty()) {
                val index = currentStreams.indexOfFirst { it.streamId == currentPlayingStream!!.streamId }
                if (index != -1) {
                    binding.rvChannels.post {
                        binding.rvChannels.layoutManager?.scrollToPosition(index)
                        binding.rvChannels.postDelayed({
                            val viewHolder = binding.rvChannels.findViewHolderForAdapterPosition(index)
                            viewHolder?.itemView?.requestFocus()
                        }, 50) // Léger délai pour s'assurer que le layout est prêt
                    }
                }
            }
        }
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (currentPlayingStream != null) {
                setFullScreen(true); Toast.makeText(this, "Retour au direct", Toast.LENGTH_SHORT).show(); return true
            }
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_DOWN) event.startTracking()
        if (binding.historyContainer.visibility == View.VISIBLE && event.action == KeyEvent.ACTION_DOWN) {
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return super.dispatchKeyEvent(event)
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_BACK) {
                binding.historyContainer.visibility = View.GONE
                if (isFullScreen) binding.playerView.requestFocus() else binding.rvChannels.requestFocus()
                return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER) return super.dispatchKeyEvent(event)
        }
        if (isFullScreen && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { zapChannel(-1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { zapChannel(1); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { setFullScreen(false); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { toggleLastChannel(); return true }
                KeyEvent.KEYCODE_DPAD_LEFT -> { toggleHistoryBar(); return true }
            }
        }
        if (!isFullScreen && binding.rvChannels.hasFocus() && event.action == KeyEvent.ACTION_DOWN) {
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { 
                binding.rvGroups.requestFocus() // MODIFIÉ : Aller aux groupes au lieu d'ouvrir le menu directement
                return true 
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun toggleLastChannel() {
        if (previousStream != null) { playStream(previousStream!!); Toast.makeText(this, "Retour : ${previousStream!!.name}", Toast.LENGTH_SHORT).show()
        } else Toast.makeText(this, "Pas de chaîne précédente", Toast.LENGTH_SHORT).show()
    }

    private fun toggleHistoryBar() {
        if (binding.historyContainer.visibility == View.VISIBLE) {
            binding.historyContainer.visibility = View.GONE; binding.playerView.requestFocus()
        } else {
            if (historyList.isNotEmpty()) {
                binding.historyContainer.visibility = View.VISIBLE
                binding.rvHistory.post { binding.rvHistory.layoutManager?.findViewByPosition(0)?.requestFocus() }
            } else Toast.makeText(this, "Aucun historique", Toast.LENGTH_SHORT).show()
        }
    }

    private fun zapChannel(direction: Int) {
        if (currentStreams.isEmpty() || currentPlayingStream == null) return
        val currentIndex = currentStreams.indexOfFirst { it.streamId == currentPlayingStream!!.streamId }
        if (currentIndex == -1) return
        var newIndex = currentIndex + direction
        if (newIndex < 0) newIndex = currentStreams.size - 1
        if (newIndex >= currentStreams.size) newIndex = 0
        playStream(currentStreams[newIndex])
        Toast.makeText(this, "${newIndex + 1}. ${currentStreams[newIndex].name}", Toast.LENGTH_SHORT).show()
    }

    private fun setupBackPressLogic() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    binding.rightSettingsContainer.visibility == View.VISIBLE -> closeRightSettings()
                    binding.historyContainer.visibility == View.VISIBLE -> binding.historyContainer.visibility = View.GONE
                    isFullScreen -> setFullScreen(false)
                    binding.sideMenuContainer.visibility == View.VISIBLE -> closeSideMenu()
                    binding.rvChannels.hasFocus() -> openSideMenu()
                    else -> showExitConfirmationDialog()
                }
            }
        })
    }

    private fun showExitConfirmationDialog() {
        AlertDialog.Builder(this).setTitle("Quitter OpenTV").setMessage("Voulez-vous vraiment quitter ?")
            .setPositiveButton("Oui") { _, _ -> finish() }.setNegativeButton("Non", null).show()
    }

    private fun setupNavigationLogic() {
        binding.btnLiveTv.setOnClickListener { changeMode("LIVE"); closeSideMenu() }
        binding.btnMovies.setOnClickListener { changeMode("VOD"); closeSideMenu() }
        binding.btnSeries.setOnClickListener { changeMode("SERIES"); closeSideMenu() }
        binding.btnSettings.setOnClickListener { openRightSettings(); closeSideMenu() }
        val menuItems = listOf(binding.btnLiveTv, binding.btnMovies, binding.btnSeries, binding.btnSettings)
        for (item in menuItems) {
            item.setOnKeyListener { v, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { closeSideMenu(); return@setOnKeyListener true }
                false
            }
        }
    }

    private fun openSideMenu() {
        if (binding.sideMenuContainer.visibility != View.VISIBLE) {
            binding.sideMenuContainer.visibility = View.VISIBLE
            binding.rvChannels.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            binding.sideMenuContainer.alpha = 0f
            binding.sideMenuContainer.animate().alpha(1f).setDuration(200).start()
            if (currentConfig == null) binding.btnSettings.requestFocus() else binding.btnLiveTv.requestFocus()
        }
    }

    private fun closeSideMenu() {
        if (binding.sideMenuContainer.visibility == View.VISIBLE) {
            binding.sideMenuContainer.visibility = View.GONE
            binding.rvChannels.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            binding.rvChannels.requestFocus()
        }
    }

    private fun setupSettingsNavigation() {
        setupSettingsActions()
        val settingsItems = listOf(binding.settingBtnPlaylists, binding.settingBtnEpg, binding.settingBtnAppearance, binding.settingBtnPlayer, binding.settingBtnAbout)
        for (item in settingsItems) {
            item.setOnKeyListener { v, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { closeRightSettings(); return@setOnKeyListener true }
                false
            }
        }
    }

    private fun openRightSettings() {
        if (binding.rightSettingsContainer.visibility != View.VISIBLE) {
            binding.rightSettingsContainer.visibility = View.VISIBLE
            binding.rvChannels.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            binding.sideMenuContainer.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            binding.rightSettingsContainer.translationX = 300f
            binding.rightSettingsContainer.animate().translationX(0f).setDuration(200).start()
            binding.settingBtnPlaylists.postDelayed({ binding.settingBtnPlaylists.requestFocus() }, 100)
        }
    }

    private fun closeRightSettings() {
        if (binding.rightSettingsContainer.visibility == View.VISIBLE) {
            binding.rightSettingsContainer.visibility = View.GONE
            binding.rvChannels.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            binding.sideMenuContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            openSideMenu()
        }
    }

    private fun setupSettingsActions() {
        binding.settingBtnPlaylists.setOnClickListener { showXtreamDialog() }
        binding.settingBtnAbout.setOnClickListener {
            AlertDialog.Builder(this).setTitle("OpenTV").setMessage("Version 1.0\nKotlin Dev.").setPositiveButton("OK", null).show()
        }
        val na = View.OnClickListener { Toast.makeText(this, "Bientôt disponible", Toast.LENGTH_SHORT).show() }
        binding.settingBtnEpg.setOnClickListener(na); binding.settingBtnAppearance.setOnClickListener(na); binding.settingBtnPlayer.setOnClickListener(na)
    }
    
    override fun onStop() {
        super.onStop()
        saveLastPlayed()
        if (isFinishing) {
            player?.release()
            player = null
        } else {
            player?.pause()
        }
    }

    override fun onStart() {
        super.onStart()
        initializePlayer()
    }
}