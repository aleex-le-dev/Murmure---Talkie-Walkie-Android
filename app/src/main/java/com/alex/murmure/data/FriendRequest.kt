package com.alex.murmure.data

/** Demande d'ami en attente : friendRequests/{from}_{to}. */
data class FriendRequest(
    val from: String = "",
    val fromPseudo: String = "",
    val to: String = "",
    val toPseudo: String = "",
)
