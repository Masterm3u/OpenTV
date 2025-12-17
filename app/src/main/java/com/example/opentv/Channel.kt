package com.example.opentv

// Une "data class" est faite juste pour stocker de l'info
data class Channel(
    val name: String,
    val group: String,
    val url: String,
    val logoUrl: String
)