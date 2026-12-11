package com.alex.murmure.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.tasks.await

/**
 * Accès aux données utilisateurs/amis dans Firestore.
 *
 * Structure Firestore :
 *   users/{uid}  ->  UserProfile
 * Le champ "pseudoLower" sert aux recherches insensibles à la casse.
 */
class UserRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private val users get() = db.collection("users")

    /** Récupère le profil de l'utilisateur connecté, ou null s'il n'existe pas encore. */
    suspend fun currentProfile(): UserProfile? {
        val uid = auth.currentUser?.uid ?: return null
        val snap = users.document(uid).get().await()
        return snap.toObject(UserProfile::class.java)
    }

    /** Vrai si le pseudo est déjà pris par quelqu'un d'autre. */
    suspend fun isPseudoTaken(pseudo: String): Boolean {
        val q = users.whereEqualTo("pseudoLower", pseudo.lowercase()).get().await()
        return q.documents.any { it.id != auth.currentUser?.uid }
    }

    /** Crée ou met à jour le profil avec le pseudo choisi. */
    suspend fun savePseudo(pseudo: String, photoUrl: String) {
        val user = auth.currentUser ?: error("Non connecté")
        val profile = UserProfile(
            uid = user.uid,
            pseudo = pseudo,
            pseudoLower = pseudo.lowercase(),
            photoUrl = photoUrl,
            friends = emptyList()
        )
        // merge = ne pas écraser la liste d'amis si elle existe déjà
        users.document(user.uid).set(profile, com.google.firebase.firestore.SetOptions.merge()).await()
    }

    /** Cherche un utilisateur par pseudo exact (pour l'ajout d'ami). */
    suspend fun findByPseudo(pseudo: String): UserProfile? {
        val q = users.whereEqualTo("pseudoLower", pseudo.lowercase()).limit(1).get().await()
        return q.documents.firstOrNull()?.toObject(UserProfile::class.java)
    }

    private val requests get() = db.collection("friendRequests")

    /** Demandes d'ami reçues, en temps réel. */
    fun listenRequests(onChange: (List<FriendRequest>) -> Unit): ListenerRegistration? {
        val me = auth.currentUser?.uid ?: return null
        return requests.whereEqualTo("to", me).addSnapshotListener { snap, _ ->
            onChange(snap?.toObjects(FriendRequest::class.java).orEmpty())
        }
    }

    /** Envoie une demande : l'ami n'est ajouté qu'une fois qu'elle est acceptée. */
    suspend fun sendFriendRequest(to: UserProfile) {
        val me = currentProfile() ?: error("Non connecté")
        if (me.uid == to.uid) error("Impossible de s'ajouter soi-même")
        if (to.uid in me.friends) error("@${to.pseudo} est déjà dans tes proches")
        requests.document("${me.uid}_${to.uid}").set(
            mapOf(
                "from" to me.uid, "fromPseudo" to me.pseudo, "to" to to.uid,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    /** Accepte : chacun ajoute l'autre, et la demande disparaît. */
    suspend fun acceptRequest(req: FriendRequest) {
        val me = auth.currentUser?.uid ?: error("Non connecté")
        db.runBatch { batch ->
            batch.update(users.document(me), "friends", FieldValue.arrayUnion(req.from))
            batch.update(users.document(req.from), "friends", FieldValue.arrayUnion(me))
            batch.delete(requests.document("${req.from}_$me"))
        }.await()
    }

    suspend fun declineRequest(req: FriendRequest) {
        requests.document("${req.from}_${req.to}").delete().await()
    }

    /** Retire un ami des deux côtés. */
    suspend fun removeFriend(friendUid: String) {
        val me = auth.currentUser?.uid ?: error("Non connecté")
        db.runBatch { batch ->
            batch.update(users.document(me), "friends", FieldValue.arrayRemove(friendUid))
            batch.update(users.document(friendUid), "friends", FieldValue.arrayRemove(me))
        }.await()
    }

    /** Enregistre/actualise le jeton de notifications push de l'utilisateur. */
    suspend fun updateFcmToken(token: String) {
        val uid = auth.currentUser?.uid ?: return
        users.document(uid).update("fcmToken", token).await()
    }

    /** Met à jour la présence (en ligne + dernière activité). */
    suspend fun setOnline(online: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        runCatching {
            users.document(uid).update(
                mapOf("online" to online, "lastSeen" to FieldValue.serverTimestamp())
            ).await()
        }
    }

    /** Ajoute un appel à l'historique (côté utilisateur courant). */
    suspend fun logCall(record: CallRecord) {
        val uid = auth.currentUser?.uid ?: return
        val data = hashMapOf(
            "peerUid" to record.peerUid,
            "peerPseudo" to record.peerPseudo,
            "outgoing" to record.outgoing,
            "connected" to record.connected,
            "durationSec" to record.durationSec,
            "at" to FieldValue.serverTimestamp()
        )
        users.document(uid).collection("history").add(data).await()
    }

    /** Charge l'historique des appels, le plus récent d'abord. */
    suspend fun loadHistory(limit: Long = 50): List<CallRecord> {
        val uid = auth.currentUser?.uid ?: return emptyList()
        return users.document(uid).collection("history")
            .orderBy("at", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(limit).get().await()
            .toObjects(CallRecord::class.java)
    }

    /** Charge les profils complets de la liste d'amis. */
    suspend fun loadFriends(): List<UserProfile> {
        val me = currentProfile() ?: return emptyList()
        if (me.friends.isEmpty()) return emptyList()
        // Firestore limite "whereIn" à 30 éléments ; on découpe par paquets.
        return me.friends.chunked(30).flatMap { chunk ->
            users.whereIn("uid", chunk).get().await()
                .toObjects(UserProfile::class.java)
        }
    }
}
