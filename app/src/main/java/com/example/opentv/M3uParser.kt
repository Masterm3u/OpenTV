package com.example.opentv

class M3uParser {

    fun parse(content: String): List<Channel> {
        val channels = mutableListOf<Channel>()
        val lines = content.lines()

        var currentName = ""
        var currentGroup = "Non classé"
        var currentLogo = ""

        for (line in lines) {
            val trimmedLine = line.trim()

            if (trimmedLine.startsWith("#EXTINF:")) {
                // On essaie de trouver le titre du groupe (group-title="...")
                currentGroup = extractValue(trimmedLine, "group-title=\"", "\"") ?: "Non classé"

                // On essaie de trouver le logo (tvg-logo="...")
                currentLogo = extractValue(trimmedLine, "tvg-logo=\"", "\"") ?: ""

                // Le nom de la chaîne est souvent après la dernière virgule
                val lastCommaIndex = trimmedLine.lastIndexOf(',')
                if (lastCommaIndex != -1) {
                    currentName = trimmedLine.substring(lastCommaIndex + 1).trim()
                } else {
                    currentName = "Chaîne inconnue"
                }

            } else if (trimmedLine.isNotEmpty() && !trimmedLine.startsWith("#")) {
                // C'est l'URL (le lien de la vidéo)
                if (currentName.isNotEmpty()) {
                    channels.add(Channel(currentName, currentGroup, trimmedLine, currentLogo))
                    // On remet à zéro pour la prochaine chaîne
                    currentName = ""
                }
            }
        }
        return channels
    }

    // Petite fonction utilitaire pour extraire du texte entre deux marqueurs
    private fun extractValue(line: String, startMarker: String, endMarker: String): String? {
        val startIndex = line.indexOf(startMarker)
        if (startIndex == -1) return null

        val valueStart = startIndex + startMarker.length
        val endIndex = line.indexOf(endMarker, valueStart)

        if (endIndex == -1) return null
        return line.substring(valueStart, endIndex)
    }
}
