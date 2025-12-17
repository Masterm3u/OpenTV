package com.example.opentv

data class Category(
    val id: String,
    val name: String
) {
    // Cette fonction permet d'afficher juste le nom dans les logs ou les listes simples
    override fun toString(): String {
        return name
    }
}