package com.alex.murmure.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.alex.murmure.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

/**
 * Gère la connexion Google avec Credential Manager (API recommandée par Google
 * depuis 2024, remplace l'ancien GoogleSignInClient déprécié).
 *
 * Le flux :
 *   1. On demande un "Google ID token" à Credential Manager.
 *   2. On l'échange contre une identité Firebase (signInWithCredential).
 */
class GoogleAuthClient(private val context: Context) {

    private val credentialManager = CredentialManager.create(context)
    private val auth = FirebaseAuth.getInstance()

    /** Lance la fenêtre de connexion Google et connecte l'utilisateur à Firebase. */
    suspend fun signIn(): Result<Unit> = try {
        val nonce = generateNonce()

        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false) // propose tous les comptes du téléphone
            .setServerClientId(context.getString(R.string.default_web_client_id))
            .setAutoSelectEnabled(true)
            .setNonce(nonce)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val response = credentialManager.getCredential(context, request)
        val credential = response.credential
        val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken

        val firebaseCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
        auth.signInWithCredential(firebaseCredential).await()
        Result.success(Unit)
    } catch (e: Exception) {
        Result.failure(e)
    }

    fun signOut() = auth.signOut()

    private fun generateNonce(): String {
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
