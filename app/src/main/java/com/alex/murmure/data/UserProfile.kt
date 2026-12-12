package com.alex.murmure.data

import com.google.firebase.Timestamp

// Profil d'un utilisateur, tel que stocké dans Firestore (collection "users").
data class UserProfile(
    val uid: String = "",
    val pseudo: String = "",
    val pseudoLower: String = "",     // version minuscule, pour la recherche d'amis
    val photoUrl: String = "",
    val friends: List<String> = emptyList(), // liste des uid des amis
    val online: Boolean = false,              // présence en ligne
    val lastSeen: Timestamp? = null,          // dernière activité
    val fcmToken: String = ""                 // jeton pour les notifications push
) {
    /**
     * Joignable : le service signale sa présence toutes les 5 minutes ([PRESENCE_MS]). Au-delà
     * de deux signaux manqués, le téléphone est éteint, sans réseau, ou l'app est arrêtée.
     */
    fun isReallyOnline(now: Long = System.currentTimeMillis()): Boolean {
        if (!online) return false
        val seen = lastSeen?.toDate()?.time ?: return false
        return now - seen < 2 * PRESENCE_MS + 60_000
    }

    companion object {
        const val PRESENCE_MS = 5 * 60_000L
    }
}
