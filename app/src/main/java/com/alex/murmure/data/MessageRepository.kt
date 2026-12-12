package com.alex.murmure.data

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.io.File

/** Messages laissés quand personne n'a répondu. Le son est à part : on ne le charge qu'au besoin. */
class MessageRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
) {
    val uid: String? get() = auth.currentUser?.uid
    private val messages get() = db.collection("messages")
    private val sounds get() = db.collection("messageAudio")

    /** Mes messages, le plus récent d'abord, en temps réel. */
    fun watch(): Flow<List<VoiceMessage>> = callbackFlow {
        val me = auth.currentUser?.uid ?: run { close(); return@callbackFlow }
        val listener = messages.whereEqualTo("to", me).addSnapshotListener { snap, e ->
            if (e != null) close(e)
            else trySend(snap?.toObjects(VoiceMessage::class.java).orEmpty()
                .sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE })
        }
        awaitClose { listener.remove() }
    }

    /** N'attend pas le serveur : sans réseau, Firestore enverra le message à son retour. */
    fun leave(id: String, fromPseudo: String, to: String, audio: ByteArray, durationSec: Long) {
        val me = auth.currentUser?.uid ?: return
        db.runBatch { batch ->
            batch.set(messages.document(id), mapOf(
                "from" to me, "fromPseudo" to fromPseudo, "to" to to, "durationSec" to durationSec,
                "text" to "", "read" to false, "createdAt" to FieldValue.serverTimestamp()
            ))
            batch.set(sounds.document(id), mapOf(
                "from" to me, "to" to to, "audio" to Blob.fromBytes(audio)
            ))
        }
    }

    suspend fun setText(id: String, text: String) {
        messages.document(id).update("text", text).await()
    }

    suspend fun markRead(id: String) {
        messages.document(id).update("read", true).await()
    }

    suspend fun audio(id: String): ByteArray =
        sounds.document(id).get().await().getBlob("audio")?.toBytes() ?: error("Son introuvable")

    suspend fun delete(id: String) {
        db.runBatch { batch ->
            batch.delete(messages.document(id))
            batch.delete(sounds.document(id))
        }.await()
    }

    companion object {
        /** Son gardé sur le téléphone, pour ne le télécharger qu'une fois. */
        fun soundFile(context: Context, id: String) = File(context.cacheDir, "message-$id.m4a")

        /** À la déconnexion : la personne suivante ne doit rien retrouver. */
        fun clearSounds(context: Context) {
            context.cacheDir.listFiles { f -> f.name.startsWith("message-") }?.forEach { it.delete() }
        }
    }
}
