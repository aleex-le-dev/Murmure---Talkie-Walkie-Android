package com.alex.murmure.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alex.murmure.data.FriendRequest
import com.alex.murmure.data.UserProfile
import com.alex.murmure.data.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class FriendsViewModel(
    private val repo: UserRepository = UserRepository()
) : ViewModel() {

    private val _friends = MutableStateFlow<List<UserProfile>>(emptyList())
    val friends: StateFlow<List<UserProfile>> = _friends.asStateFlow()

    /** Mon propre profil, pour afficher le pseudo à partager. */
    private val _me = MutableStateFlow<UserProfile?>(null)
    val me: StateFlow<UserProfile?> = _me.asStateFlow()

    /** Pseudos (en minuscules) invités depuis l'ouverture de l'app. */
    private val _sent = MutableStateFlow<Set<String>>(emptySet())
    val sent: StateFlow<Set<String>> = _sent.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _requests = MutableStateFlow<List<FriendRequest>>(emptyList())
    val requests: StateFlow<List<FriendRequest>> = _requests.asStateFlow()
    private val requestsListener = repo.listenRequests { _requests.value = it }

    init { load() }

    override fun onCleared() { requestsListener?.remove() }

    fun load() {
        viewModelScope.launch {
            _loading.value = true
            runCatching { repo.currentProfile() }.onSuccess { _me.value = it }
            runCatching { repo.loadFriends() }
                .onSuccess { _friends.value = it }
                .onFailure { _message.value = "Erreur de chargement : ${it.message}" }
            _loading.value = false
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
                if (pending != null) {
                    repo.acceptRequest(pending); "@${found.pseudo} a rejoint ta bande"
                } else {
                    repo.sendFriendRequest(found)
                    _sent.value += found.pseudo.lowercase()
                    "Invitation envoyée à @${found.pseudo}"
                }
            }.onSuccess {
                _message.value = it
                load()
            }.onFailure { _message.value = it.message }
        }
    }

    fun removeFriend(friend: UserProfile) {
        viewModelScope.launch {
            runCatching { repo.removeFriend(friend.uid) }
                .onSuccess {
                    _friends.value = _friends.value.filterNot { it.uid == friend.uid }
                    _message.value = "@${friend.pseudo} ne fait plus partie de ta bande"
                }
                .onFailure { _message.value = "Suppression impossible : ${it.message}" }
        }
    }

    fun accept(req: FriendRequest) {
        viewModelScope.launch {
            runCatching { repo.acceptRequest(req) }
                .onSuccess { _message.value = "@${req.fromPseudo} a rejoint ta bande"; load() }
                .onFailure { _message.value = "Impossible d'accepter : ${it.message}" }
        }
    }

    fun decline(req: FriendRequest) {
        viewModelScope.launch {
            runCatching { repo.declineRequest(req) }
                .onFailure { _message.value = "Impossible de refuser : ${it.message}" }
        }
    }

    fun clearMessage() { _message.value = null }
}
