package com.alex.murmure.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alex.murmure.data.UserRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Les grands états de l'application au démarrage. */
sealed interface AuthState {
    data object Loading : AuthState          // on vérifie la session
    data object SignedOut : AuthState        // écran de connexion Google
    data object NeedsPseudo : AuthState      // connecté mais pas de pseudo
    data object Ready : AuthState            // connecté + pseudo -> écran Amis
}

class AuthViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = UserRepository()
    private val googleClient = GoogleAuthClient(app)
    private val auth = FirebaseAuth.getInstance()

    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    init { refresh() }

    /** Décide quel écran afficher selon la session et le profil. */
    fun refresh() {
        viewModelScope.launch {
            _state.value = AuthState.Loading
            if (auth.currentUser == null) {
                _state.value = AuthState.SignedOut
                return@launch
            }
            val profile = runCatching { repo.currentProfile() }.getOrNull()
            _state.value = if (profile?.pseudo.isNullOrBlank())
                AuthState.NeedsPseudo else AuthState.Ready
        }
    }

    fun signIn() {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            googleClient.signIn()
                .onSuccess { refresh() }
                .onFailure { _error.value = "Connexion annulée ou échouée : ${it.message}" }
            _busy.value = false
        }
    }

    fun savePseudo(pseudo: String) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            val clean = pseudo.trim()
            when {
                clean.length < 3 -> _error.value = "Le pseudo doit faire au moins 3 caractères."
                !clean.matches(Regex("^[a-zA-Z0-9_.]+$")) ->
                    _error.value = "Lettres, chiffres, _ et . uniquement."
                repo.isPseudoTaken(clean) -> _error.value = "Ce pseudo est déjà pris."
                else -> {
                    runCatching {
                        repo.savePseudo(clean, auth.currentUser?.photoUrl?.toString() ?: "")
                    }.onSuccess { refresh() }
                        .onFailure { _error.value = "Erreur : ${it.message}" }
                }
            }
            _busy.value = false
        }
    }

    fun signOut() {
        googleClient.signOut()
        _state.value = AuthState.SignedOut
    }

    fun clearError() { _error.value = null }
}
