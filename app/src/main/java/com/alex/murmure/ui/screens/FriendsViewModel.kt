package com.alex.murmure.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alex.murmure.data.FriendRequest
import com.alex.murmure.data.UserProfile
import com.alex.murmure.data.UserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class FriendsViewModel(
    private val repo: UserRepository = UserRepository()
) : ViewModel() {

    private val _friends = MutableStateFlow<List<UserProfile>>(emptyList())
    val friends: StateFlow<List<UserProfile>> = _friends.asStateFlow()

    /** Mon propre profil, pour afficher le pseudo à partager. */
    private val _me = MutableStateFlow<UserProfile?>(null)
    val me: StateFlow<UserProfile?> = _me.asStateFlow()

    /** Pseudos (en minuscules) invités et qui n'ont pas encore répondu. */
    private val _sent = MutableStateFlow<Set<String>>(emptySet())
    val sent: StateFlow<Set<String>> = _sent.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _requests = MutableStateFlow<List<FriendRequest>>(emptyList())
    val requests: StateFlow<List<FriendRequest>> = _requests.asStateFlow()

    private var account: String? = null
    /** Nouveaux membres dont il reste à annoncer l'arrivée, une fois leur profil reçu. */
    private val newcomers = mutableSetOf<String>()

    /** Suit ma bande et mes invitations en direct, tant que l'écran est visible. */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun watch() = coroutineScope {
        if (account != repo.uid) reset()
        launch {
            repo.watchMe().onEach(::onMe).map { it?.friends.orEmpty() }.distinctUntilChanged()
                .flatMapLatest { repo.watchProfiles(it) }
                .collectSafely { _friends.value = it; _loading.value = false; welcome(it) }
        }
        launch { repo.watchReceived().collectSafely { _requests.value = it } }
        launch {
            repo.watchSent().map { sent -> sent.map { it.to } }.distinctUntilChanged()
                .flatMapLatest { repo.watchProfiles(it) }
                .collectSafely { people -> _sent.value = people.map { it.pseudo.lowercase() }.toSet() }
        }
    }

    private suspend fun <T> Flow<T>.collectSafely(action: (T) -> Unit) = catch {
        _loading.value = false
        // Se déconnecter coupe les écoutes : ce n'est pas une erreur à montrer.
        if (repo.uid != null) _message.value = "Erreur de chargement : ${it.message}"
    }.collect { action(it) }

    private fun reset() {
        account = repo.uid
        newcomers.clear()
        _me.value = null
        _friends.value = emptyList()
        _requests.value = emptyList()
        _sent.value = emptySet()
        _loading.value = true
    }

    private fun onMe(profile: UserProfile?) {
        _me.value?.let { before -> newcomers += profile?.friends.orEmpty() - before.friends.toSet() }
        _me.value = profile
    }

    /** Vaut dans les deux sens : j'ai accepté une invitation, ou on a accepté la mienne. */
    private fun welcome(friends: List<UserProfile>) {
        val arrived = friends.filter { newcomers.remove(it.uid) }
        if (arrived.isNotEmpty()) _message.value =
            arrived.joinToString { "@${it.pseudo}" } +
                if (arrived.size == 1) " a rejoint ta bande" else " ont rejoint ta bande"
    }

    /** Les listes sont déjà en direct : on vérifie surtout que le réseau répond. */
    suspend fun checkServer() {
        val ok = withTimeoutOrNull(8_000) { runCatching { repo.checkServer() }.isSuccess } == true
        if (!ok) _message.value = "Impossible d'actualiser. Vérifie ton réseau."
    }

    /** [onDone] reçoit le message d'erreur, ou null si le pseudo est changé. */
    fun rename(pseudo: String, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            runCatching { repo.renamePseudo(pseudo) }
                .onSuccess { _message.value = "Ton pseudo est maintenant @${pseudo.trim()}"; onDone(null) }
                .onFailure { onDone(it.message ?: "Changement impossible.") }
        }
    }

    fun addFriend(pseudo: String) {
        viewModelScope.launch {
            val clean = pseudo.trim().removePrefix("@")
            if (clean.length < 3) { _message.value = "Pseudo trop court."; return@launch }
            runCatching {
                val found = repo.findByPseudo(clean) ?: error("Aucun utilisateur « $clean »")
                // Si cette personne m'a déjà fait une demande, ajouter = accepter.
                val pending = _requests.value.firstOrNull { it.from == found.uid }
                if (pending != null) repo.acceptRequest(pending)
                else {
                    repo.sendFriendRequest(found)
                    _message.value = "Invitation envoyée à @${found.pseudo}"
                }
            }.onFailure { _message.value = it.message }
        }
    }

    fun removeFriend(friend: UserProfile) {
        viewModelScope.launch {
            runCatching { repo.removeFriend(friend.uid) }
                .onSuccess { _message.value = "@${friend.pseudo} ne fait plus partie de ta bande" }
                .onFailure { _message.value = "Suppression impossible : ${it.message}" }
        }
    }

    fun accept(req: FriendRequest) {
        viewModelScope.launch {
            runCatching { repo.acceptRequest(req) }
                .onFailure { _message.value = "Impossible d'accepter : ${it.message}" }
        }
    }

    fun decline(req: FriendRequest) {
        viewModelScope.launch {
            runCatching { repo.declineRequest(req) }
                .onFailure { _message.value = "Impossible de refuser : ${it.message}" }
        }
    }

    fun notify(message: String) { _message.value = message }

    fun clearMessage() { _message.value = null }
}
