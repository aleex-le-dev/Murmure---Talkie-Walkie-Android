package com.alex.murmure.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId

/** Ce que quelqu'un m'a dit sans que je réponde : messages/{id}, le son étant dans messageAudio/{id}. */
data class VoiceMessage(
    @DocumentId val id: String = "",
    val from: String = "",
    val fromPseudo: String = "",
    val to: String = "",
    val durationSec: Long = 0,
    val text: String = "",          // vide tant que la transcription n'est pas faite
    val read: Boolean = false,      // écouté, ou répondu
    val createdAt: Timestamp? = null,
)
