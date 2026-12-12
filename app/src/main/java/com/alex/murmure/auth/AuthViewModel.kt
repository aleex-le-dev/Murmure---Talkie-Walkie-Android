package com.alex.murmure.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alex.murmure.data.MessageRepository
import com.alex.murmure.data.UserRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
            // Une lecture ratée n'est pas un compte sans profil : on réessaie avant de conclure.
            var read = runCatching { repo.currentProfile() }
            repeat(5) {
                if (read.isSuccess) return@repeat
                delay(2_000)
                read = runCatching { repo.currentProfile() }
            }
            val profile = read.getOrElse {
                _error.value = "Connexion impossible. Vérifie ton réseau et réessaie."
                _state.value = AuthState.SignedOut
                return@launch
            }
            // Sans réseau, on ne sait pas : on laisse entrer.
            val mine = withTimeoutOrNull(5_000) {
                runCatching { repo.claimPseudo() }.getOrNull()
            } ?: true
            if (!mine) _error.value =
                "« ${profile?.pseudo} » appartient à quelqu'un d'autre. Choisis un nouveau pseudo, tu gardes ta bande."
            _state.value = if (!mine || profile?.pseudo.isNullOrBlank())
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
            runCatching {
                repo.savePseudo(pseudo, auth.currentUser?.photoUrl?.toString() ?: "")
            }.onSuccess { refresh() }
                .onFailure { _error.value = it.message }
            _busy.value = false
        }
    }

    fun signOut() {
        viewModelScope.launch {
            _state.value = AuthState.Loading
            // Avant de se déconnecter : après, la base refuse l'écriture. Sans réseau, on n'attend pas.
            withTimeoutOrNull(3_000) { runCatching { repo.leave() } }
            MessageRepository.clearSounds(getApplication())
            googleClient.signOut()
            _state.value = AuthState.SignedOut
        }
    }

    fun clearError() { _error.value = null }
}
