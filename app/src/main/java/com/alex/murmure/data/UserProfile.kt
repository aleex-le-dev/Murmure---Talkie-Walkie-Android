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
    /** En ligne si le drapeau est vrai ET vu il y a moins de 2 minutes. */
    fun isReallyOnline(): Boolean {
        if (!online) return false
        val seen = lastSeen?.toDate()?.time ?: return false
        return System.currentTimeMillis() - seen < 2 * 60 * 1000
    }
}
