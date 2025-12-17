package com.example.opentv

import android.graphics.Color
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy

class ChannelsAdapter(
    private var streams: List<Stream>,
    private var gridMode: Boolean,
    private val onStreamSelected: (Stream) -> Unit,
    private val onStreamFocused: (Stream) -> Unit,
    private val onLoadEpg: (Stream, Int) -> Unit // Callback pour charger l'EPG
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        const val TYPE_LIST = 0
        const val TYPE_GRID = 1
        
        // CONFIGURATION CRITIQUE
        // 1 Heure = 240dp => 30 Minutes = 120dp => 1 Minute = 4dp
        const val DP_PER_MINUTE = 4.0 
    }
    
    // Heure de début de la grille (Fixe pour l'instant, ex: l'heure actuelle arrondie à l'heure précédente)
    var gridStartTimeMillis: Long = System.currentTimeMillis()

    override fun getItemViewType(position: Int): Int {
        return if (gridMode) TYPE_GRID else TYPE_LIST
    }

    // --- VUES (ViewHolders) ---

    // ViewHolder pour la LISTE (TV Direct - Style EPG Timeline)
    class ListViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val channelContainer: LinearLayout = view.findViewById(R.id.channelContainer)
        val tvName: TextView = view.findViewById(R.id.tvName)
        val tvNum: TextView = view.findViewById(R.id.tvChannelNumber)
        val imgIcon: ImageView = view.findViewById(R.id.imgIcon)
        
        // Le ScrollView horizontal de la ligne
        val hsvPrograms: HorizontalScrollView = view.findViewById(R.id.hsvPrograms)
        // Le conteneur où on injecte les blocs
        val programsContainer: LinearLayout = view.findViewById(R.id.programsContainer)
    }

    // ViewHolder pour la GRILLE (Films / Séries)
    class GridViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(R.id.tvTitle)
        val imgPoster: ImageView = view.findViewById(R.id.imgPoster)
    }

    // --- CRÉATION DES VUES ---

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == TYPE_GRID) {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_movie, parent, false)
            view.isFocusable = true
            view.isFocusableInTouchMode = true
            GridViewHolder(view)
        } else {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_stream, parent, false)
            view.isFocusable = true
            view.isFocusableInTouchMode = true
            ListViewHolder(view)
        }
    }

    // --- LIAISON DES DONNÉES ---

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val stream = streams[position]
        val context = holder.itemView.context

        // Helper pour convertir dp en pixels
        fun dpToPx(dp: Int): Int {
            return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp.toFloat(),
                context.resources.displayMetrics
            ).toInt()
        }

        // 1. GESTION DU FORMAT
        val layoutParams = holder.itemView.layoutParams

        if (getItemViewType(position) == TYPE_GRID) {
            // ... (Code Films inchangé) ...
             // ==================================================
            // MODE FILM / SÉRIE (Poster)
            // ==================================================
            layoutParams.height = dpToPx(360)
            layoutParams.width = ViewGroup.LayoutParams.MATCH_PARENT

            val gridHolder = holder as GridViewHolder
            gridHolder.tvTitle.text = stream.name

            gridHolder.imgPoster.scaleType = ImageView.ScaleType.FIT_XY

            Glide.with(context)
                .load(stream.iconUrl)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .placeholder(android.R.drawable.ic_menu_gallery)
                .error(android.R.drawable.ic_menu_gallery)
                .into(gridHolder.imgPoster)

            // --- FOCUS POSTER ---
            gridHolder.itemView.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    onStreamFocused(stream)
                    gridHolder.imgPoster.setPadding(6, 6, 6, 6)
                    v.animate().scaleX(1.08f).scaleY(1.08f).setDuration(150).start()
                    v.elevation = 20f
                    v.setBackgroundColor(Color.TRANSPARENT)
                } else {
                    gridHolder.imgPoster.setPadding(0, 0, 0, 0)
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(150).start()
                    v.elevation = 0f
                    v.setBackgroundColor(Color.TRANSPARENT)
                }
            }

        } else {
            // ==================================================
            // MODE TV DIRECT (Style Timeline Dynamique)
            // ==================================================
            layoutParams.height = dpToPx(70)
            layoutParams.width = ViewGroup.LayoutParams.MATCH_PARENT

            val listHolder = holder as ListViewHolder
            listHolder.tvName.text = stream.name
            listHolder.tvNum.text = (position + 1).toString()
            listHolder.imgIcon.scaleType = ImageView.ScaleType.FIT_CENTER

            if (stream.iconUrl.isNotEmpty()) {
                Glide.with(context).load(stream.iconUrl).into(listHolder.imgIcon)
            } else {
                listHolder.imgIcon.setImageResource(android.R.drawable.ic_menu_gallery)
            }

            // --- GESTION EPG DYNAMIQUE ---
            
            // NETTOYAGE
            listHolder.programsContainer.removeAllViews()

            if (stream.epgLoaded) {
                // Fenêtre de 12h en ms
                val gridEndTimeMillis = gridStartTimeMillis + (12 * 60 * 60 * 1000)
                
                // On utilise la liste complète si elle existe, sinon on fallback sur current/next si la liste est vide
                // (Au cas où le parsing n'a pas encore rempli fullEpgList mais que current/next sont là)
                var programs = stream.fullEpgList
                
                // Fallback temporaire si fullEpgList est vide mais qu'on a des infos simples
                if (programs.isEmpty() && stream.epgTitle != null) {
                    val list = mutableListOf<EpgProgram>()
                    // Programme actuel
                    list.add(EpgProgram(stream.epgTitle!!, stream.epgDescription ?: "", stream.epgStartTimestamp, stream.epgEndTimestamp, stream.epgStart ?: "", stream.epgEnd ?: ""))
                    // Programme suivant
                    if (stream.nextEpgTitle != null) {
                        list.add(EpgProgram(stream.nextEpgTitle!!, "", stream.nextEpgStartTimestamp, stream.nextEpgEndTimestamp, stream.nextEpgStart ?: "", stream.nextEpgEnd ?: ""))
                    }
                    programs = list
                }
                
                if (programs.isNotEmpty()) {
                    for (prog in programs) {
                        // Vérifier si le programme chevauche la fenêtre [StartGrid, EndGrid]
                        // Un programme est visible s'il finit APRES le début de la grille ET commence AVANT la fin de la grille
                        if (prog.endTimestamp > gridStartTimeMillis && prog.startTimestamp < gridEndTimeMillis) {
                            
                            // Calcul largeur
                            val widthDp = calculateProgramWidthDp(prog.startTimestamp, prog.endTimestamp, gridStartTimeMillis)
                            val widthPx = dpToPx(widthDp)

                            // Création de la Vue Programme
                            val progView = TextView(context)
                            progView.text = "${prog.startTime} ${prog.title}"
                            progView.textSize = 12f
                            progView.setTextColor(Color.WHITE)
                            progView.maxLines = 1
                            progView.ellipsize = TextUtils.TruncateAt.END
                            progView.gravity = Gravity.CENTER_VERTICAL
                            progView.setPadding(dpToPx(10), 0, dpToPx(10), 0)
                            
                            // Background simple pour l'instant (gris foncé avec bordure si possible)
                            // Idéalement R.drawable.bg_epg_program
                            progView.setBackgroundColor(Color.parseColor("#252525")) 
                            
                            // Layout Params
                            val params = LinearLayout.LayoutParams(widthPx, LinearLayout.LayoutParams.MATCH_PARENT)
                            params.marginEnd = dpToPx(1) // Petit espace entre les blocs
                            progView.layoutParams = params
                            
                            // Navigation : Rendre focusable pour la télécommande
                            progView.isFocusable = true
                            progView.isFocusableInTouchMode = true
                            
                            progView.setOnFocusChangeListener { v, hasFocus ->
                                if (hasFocus) {
                                    v.setBackgroundColor(Color.parseColor("#007AFF")) // Focus Bleu
                                    onStreamFocused(stream) // Update info haut
                                    
                                    // Optionnel : Scroller la grille globale pour aligner ?
                                    // C'est complexe car on est dans un HorizontalScrollView interne
                                } else {
                                    v.setBackgroundColor(Color.parseColor("#252525"))
                                }
                            }
                            
                            progView.setOnClickListener { onStreamSelected(stream) }

                            listHolder.programsContainer.addView(progView)
                        }
                    }
                } else {
                    // Pas de programmes -> Afficher "Pas d'info" sur toute la largeur (12h)
                     val emptyView = TextView(context)
                     emptyView.text = "Pas d'information EPG disponible"
                     emptyView.setTextColor(Color.parseColor("#666666"))
                     emptyView.gravity = Gravity.CENTER_VERTICAL
                     emptyView.setPadding(dpToPx(10), 0, 0, 0)
                     emptyView.layoutParams = LinearLayout.LayoutParams(dpToPx(12 * 240), LinearLayout.LayoutParams.MATCH_PARENT)
                     listHolder.programsContainer.addView(emptyView)
                }
            } else {
                // Mode Chargement
                val loadingView = TextView(context)
                loadingView.text = "Chargement..."
                loadingView.setTextColor(Color.GRAY)
                loadingView.gravity = Gravity.CENTER_VERTICAL
                loadingView.setPadding(dpToPx(10), 0, 0, 0)
                loadingView.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                listHolder.programsContainer.addView(loadingView)
                
                onLoadEpg(stream, position)
            }

            // --- FOCUS LISTE ---
            holder.itemView.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    onStreamFocused(stream)
                    listHolder.channelContainer.setBackgroundColor(Color.parseColor("#007AFF")) // Bleu vif
                } else {
                    listHolder.channelContainer.setBackgroundColor(Color.parseColor("#1A1A1A")) // Retour gris sombre
                }
            }
        }

        holder.itemView.layoutParams = layoutParams

        holder.itemView.setOnClickListener {
            onStreamSelected(stream)
        }
        
        holder.itemView.setOnKeyListener { v, keyCode, event ->
             if (event.action == KeyEvent.ACTION_DOWN) {
                val rv = v.parent as RecyclerView
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP && position == 0) {
                    val lastIndex = streams.size - 1
                    rv.scrollToPosition(lastIndex)
                    rv.post { rv.findViewHolderForAdapterPosition(lastIndex)?.itemView?.requestFocus() }
                    return@setOnKeyListener true
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && position == streams.size - 1) {
                    rv.scrollToPosition(0)
                    rv.post { rv.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
                    return@setOnKeyListener true
                }
            }
            false
        }
    }

    override fun getItemCount() = streams.size

    fun updateStreams(newStreams: List<Stream>, newGridMode: Boolean) {
        streams = newStreams
        gridMode = newGridMode
        
        // Mise à jour de l'heure de début de la grille pour les calculs (ex: heure pleine précédente)
        val now = System.currentTimeMillis()
        // On aligne sur les 30 min ou 1h précédentes pour que ça colle à la Timeline
        // (Pour l'instant on prend NOW, mais idéalement c'est synchronisé avec la Timeline Ruler)
        gridStartTimeMillis = now
        
        notifyDataSetChanged()
    }
    
    // --- NOUVELLE LOGIQUE DE CALCUL ---
    private fun calculateProgramWidthDp(startMs: Long, endMs: Long, gridStartMs: Long): Int {
        if (startMs == 0L || endMs == 0L) return 120 // Valeur par défaut si pas d'info

        // 1. Si le programme finit AVANT le début de la grille, largeur 0 (il est passé)
        if (endMs < gridStartMs) return 0

        // 2. Calcul du début visible (max entre le vrai début et le début de la grille)
        // Si le programme a commencé il y a 1h, on le "coupe" visuellement pour qu'il commence au bord gauche
        val visibleStart = Math.max(startMs, gridStartMs)
        
        // 3. Calcul de la durée visible en minutes
        val durationMillis = endMs - visibleStart
        val durationMinutes = durationMillis.toDouble() / (1000 * 60)
        
        // 4. Conversion en DP
        var width = (durationMinutes * DP_PER_MINUTE).toInt()
        
        return width
    }
}