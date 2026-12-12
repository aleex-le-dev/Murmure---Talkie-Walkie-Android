package com.alex.murmure.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Accès aux données utilisateurs/amis dans Firestore.
 *
 * Structure Firestore :
 *   users/{uid}         ->  UserProfile, lisible par sa bande seulement
 *   pseudos/@{minuscules}  ->  à qui appartient un pseudo : une fiche par pseudo, donc pas de doublon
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

    /** Échoue si le serveur est injoignable, au lieu de se contenter du cache. */
    suspend fun checkServer() {
        val me = uid ?: return
        users.document(me).get(Source.SERVER).await()
    }

    val uid: String? get() = auth.currentUser?.uid

    /** Mon profil, en temps réel. */
    fun watchMe(): Flow<UserProfile?> = callbackFlow {
        val me = uid ?: run { close(); return@callbackFlow }
        val listener = users.document(me).addSnapshotListener { snap, e ->
            if (e != null) close(e) else trySend(snap?.toObject(UserProfile::class.java))
        }
        awaitClose { listener.remove() }
    }

    /** Les profils de ma bande, en temps réel : ceux qui m'ont aussi dans la leur. */
    fun watchFriends(): Flow<List<UserProfile>> =
        watch(users.whereArrayContains("friends", uid.orEmpty()))

    private inline fun <reified T : Any> watch(query: Query): Flow<List<T>> = callbackFlow {
        val listener = query.addSnapshotListener { snap, e ->
            if (e != null) close(e) else trySend(snap?.toObjects(T::class.java).orEmpty())
        }
        awaitClose { listener.remove() }
    }

    /**
     * Renvoie le pseudo nettoyé s'il est utilisable ; sinon échoue avec un message affichable.
     * On interroge le serveur, car le cache ne sait pas si un pseudo est pris.
     */
    suspend fun validPseudo(raw: String): String {
        val pseudo = raw.trim()
        require(pseudo.length >= 3) { "Le pseudo doit faire au moins 3 caractères." }
        require(pseudo.length <= 20) { "Le pseudo doit faire 20 caractères au plus." }
        require(pseudo.matches(PSEUDO)) { "Lettres, chiffres, _ et . uniquement." }
        val current = try {
            owner(pseudo).get(Source.SERVER).await()
        } catch (e: FirebaseFirestoreException) {
            throw IllegalStateException("Connexion impossible. Vérifie ton réseau et réessaie.", e)
        }
        require(!current.exists() || current.getString("uid") == uid) { "Ce pseudo est déjà pris." }
        return pseudo
    }

    /** Change mon pseudo, sans toucher au reste du profil. */
    suspend fun renamePseudo(raw: String) {
        val me = currentProfile() ?: error("Non connecté")
        val pseudo = validPseudo(raw)
        // L'ancien n'est libéré que s'il était bien à moi.
        val old = owner(me.pseudo.ifBlank { pseudo }).takeIf { it != owner(pseudo) }
            ?.takeIf { it.get().await().getString("uid") == me.uid }
        db.runBatch { batch ->
            batch.set(owner(pseudo), mapOf("uid" to me.uid, "pseudo" to pseudo))
            batch.update(users.document(me.uid), "pseudo", pseudo, "pseudoLower", pseudo.lowercase())
            old?.let { batch.delete(it) }
        }.await()
        // Mes invitations en attente portent l'ancien nom. Si l'une vient d'être acceptée,
        // elle n'existe plus : sans conséquence.
        runCatching {
            requests.whereEqualTo("from", me.uid).get().await().documents.forEach {
                runCatching { it.reference.update("fromPseudo", pseudo).await() }
            }
        }
    }

    /** Choisit un pseudo : crée le profil, ou change seulement le nom s'il existe déjà. */
    suspend fun savePseudo(raw: String, photoUrl: String) {
        val user = auth.currentUser ?: error("Non connecté")
        if (currentProfile() != null) return renamePseudo(raw)
        val pseudo = validPseudo(raw)
        val profile = UserProfile(
            uid = user.uid, pseudo = pseudo, pseudoLower = pseudo.lowercase(), photoUrl = photoUrl)
        db.runBatch { batch ->
            batch.set(owner(pseudo), mapOf("uid" to user.uid, "pseudo" to pseudo))
            batch.set(users.document(user.uid), profile)
        }.await()
    }

    /** Le « @ » évite les noms que Firestore interdit, comme « __nom__ ». */
    private fun owner(pseudo: String) = db.collection("pseudos").document("@" + pseudo.lowercase())

    /** Cherche à qui appartient un pseudo (pour inviter). Ne donne accès à rien d'autre du profil. */
    suspend fun findByPseudo(pseudo: String): PseudoOwner? {
        if (!pseudo.matches(PSEUDO)) return null
        owner(pseudo).get().await().toObject(PseudoOwner::class.java)?.let { return it }
        // Quelqu'un qui n'a pas encore mis l'app à jour n'a pas réservé son pseudo. Refusé, donc
        // ignoré, une fois la transition terminée (voir firestore.rules).
        return runCatching {
            users.whereEqualTo("pseudoLower", pseudo.lowercase()).limit(1).get().await()
                .documents.firstOrNull()?.toObject(PseudoOwner::class.java)
        }.getOrNull()
    }

    /**
     * Réserve mon pseudo actuel, pour un compte créé avant les réservations. Faux si quelqu'un
     * d'autre le possède déjà : il faut en choisir un nouveau.
     */
    suspend fun claimPseudo(): Boolean {
        val me = currentProfile() ?: return true
        if (me.pseudo.isBlank()) return true
        val current = owner(me.pseudo).get().await()
        if (current.exists()) return current.getString("uid") == me.uid
        owner(me.pseudo).set(mapOf("uid" to me.uid, "pseudo" to me.pseudo)).await()
        return true
    }

    private val requests get() = db.collection("friendRequests")

    /** Demandes d'ami reçues, en temps réel. */
    fun watchReceived(): Flow<List<FriendRequest>> = watch(requests.whereEqualTo("to", uid))

    /** Demandes envoyées et encore sans réponse, en temps réel. */
    fun watchSent(): Flow<List<FriendRequest>> = watch(requests.whereEqualTo("from", uid))

    /** Envoie une demande : l'ami n'est ajouté qu'une fois qu'elle est acceptée. */
    suspend fun sendFriendRequest(to: PseudoOwner) {
        val me = currentProfile() ?: error("Non connecté")
        if (me.uid == to.uid) error("Impossible de s'ajouter soi-même")
        if (to.uid in me.friends) error("@${to.pseudo} est déjà dans ta bande")
        requests.document("${me.uid}_${to.uid}").set(
            mapOf(
                "from" to me.uid, "fromPseudo" to me.pseudo, "to" to to.uid,
                "toPseudo" to to.pseudo,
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

    /** À la déconnexion, tant que j'ai encore le droit d'écrire : hors ligne, et plus de push ici. */
    suspend fun leave() {
        val uid = auth.currentUser?.uid ?: return
        users.document(uid).update(
            mapOf("online" to false, "lastSeen" to FieldValue.serverTimestamp(), "fcmToken" to "")
        ).await()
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

    private companion object {
        val PSEUDO = Regex("[a-zA-Z0-9_.]{3,20}")
    }
}

/** À qui appartient un pseudo. */
data class PseudoOwner(val uid: String = "", val pseudo: String = "")
