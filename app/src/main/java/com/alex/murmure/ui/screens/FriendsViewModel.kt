package com.alex.murmure.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _loading.value = true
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
                repo.addFriend(found.uid)
                found
            }.onSuccess {
                _message.value = "@${it.pseudo} ajouté ✅"
                load()
            }.onFailure { _message.value = it.message }
        }
    }

    fun clearMessage() { _message.value = null }
}
