package com.alex.murmure.data

import com.google.firebase.Timestamp

// Un appel passé, stocké dans users/{uid}/history/{auto}.
data class CallRecord(
    val peerUid: String = "",
    val peerPseudo: String = "",
    val outgoing: Boolean = true,      // true = j'ai appelé, false = reçu
    val connected: Boolean = false,    // l'appel a-t-il abouti ?
    val durationSec: Long = 0,
    val at: Timestamp? = null
)
