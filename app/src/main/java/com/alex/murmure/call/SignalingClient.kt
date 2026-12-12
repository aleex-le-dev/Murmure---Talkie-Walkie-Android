package com.alex.murmure.call

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.tasks.await

/**
 * Signalisation WebRTC via Firestore.
 *
 * Deux téléphones ne peuvent pas se « parler » directement : ils doivent d'abord
 * échanger des informations de connexion (offre/réponse SDP + candidats réseau ICE).
 * Firestore sert de boîte aux lettres pour cet échange.
 *
 * Modèle :
 *   calls/{callId} = { caller, callee, status, offer, answer }
 *   calls/{callId}/callerCandidates/...   (candidats ICE de l'appelant)
 *   calls/{callId}/calleeCandidates/...   (candidats ICE de l'appelé)
 */
class SignalingClient(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val calls get() = db.collection("calls")

    fun callDoc(callId: String): DocumentReference = calls.document(callId)

    /** L'appelant crée la session avec son offre SDP. */
    suspend fun createCall(
        callId: String, caller: String, callerPseudo: String,
        callee: String, offerSdp: String
    ) {
        callDoc(callId).set(
            mapOf(
                "caller" to caller,
                "callerPseudo" to callerPseudo,
                "callee" to callee,
                "status" to "ringing",
                "offer" to mapOf("type" to "offer", "sdp" to offerSdp),
                "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
            )
        ).await()
    }

    /** L'appelé publie sa réponse SDP. [status] : « listening » tant qu'il n'a pas répondu de vive voix. */
    suspend fun setAnswer(callId: String, answerSdp: String, status: String) {
        callDoc(callId).update(
            mapOf(
                "answer" to mapOf("type" to "answer", "sdp" to answerSdp),
                "status" to status
            )
        ).await()
    }

    suspend fun setStatus(callId: String, status: String) {
        callDoc(callId).update("status", status).await()
    }

    /** Termine en précisant que l'appelé a coupé lui-même : il était là, pas de message à lui laisser. */
    suspend fun decline(callId: String) {
        callDoc(callId).update(mapOf("status" to "ended", "declined" to true)).await()
    }

    /** Ajoute un candidat ICE dans la sous-collection correspondante. */
    suspend fun addCandidate(callId: String, fromCaller: Boolean, data: Map<String, Any?>) {
        val sub = if (fromCaller) "callerCandidates" else "calleeCandidates"
        callDoc(callId).collection(sub).add(data).await()
    }

    /** Écoute les candidats ICE de l'autre partie. */
    fun listenCandidates(
        callId: String,
        fromCaller: Boolean,
        onCandidate: (Map<String, Any?>) -> Unit
    ): ListenerRegistration {
        val sub = if (fromCaller) "callerCandidates" else "calleeCandidates"
        return callDoc(callId).collection(sub).addSnapshotListener { snap, _ ->
            snap?.documentChanges?.forEach { change ->
                if (change.type == com.google.firebase.firestore.DocumentChange.Type.ADDED) {
                    onCandidate(change.document.data)
                }
            }
        }
    }

    /**
     * Écoute le document d'appel (réponse SDP, changement de statut). [onGone] : l'appelant
     * l'a supprimé en raccrochant (les règles Firestore répondent alors par une erreur).
     */
    fun listenCall(
        callId: String,
        onGone: () -> Unit = {},
        onUpdate: (Map<String, Any?>) -> Unit
    ): ListenerRegistration =
        callDoc(callId).addSnapshotListener { snap, error ->
            val data = snap?.data
            if (data != null) onUpdate(data)
            else if (error != null || snap?.metadata?.isFromCache == false) onGone()
        }

    /** Écoute les appels entrants destinés à moi (status = ringing). */
    fun listenIncoming(
        myUid: String,
        onIncoming: (callId: String, data: Map<String, Any?>) -> Unit
    ): ListenerRegistration =
        calls.whereEqualTo("callee", myUid).whereEqualTo("status", "ringing")
            .addSnapshotListener { snap, _ ->
                snap?.documentChanges?.forEach { change ->
                    if (change.type == com.google.firebase.firestore.DocumentChange.Type.ADDED) {
                        onIncoming(change.document.id, change.document.data)
                    }
                }
            }

    suspend fun deleteCall(callId: String) {
        // Supprime les sous-collections puis le document.
        listOf("callerCandidates", "calleeCandidates").forEach { sub ->
            val docs = callDoc(callId).collection(sub).get().await()
            docs.forEach { it.reference.delete() }
        }
        callDoc(callId).delete().await()
    }
}
