package com.alex.murmure.data

import android.util.Log
import com.alex.murmure.BuildConfig
import com.google.firebase.remoteconfig.ConfigUpdate
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigException
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Dernière version publiée, annoncée par publier.ps1 dans Remote Config.
 * Ne passe pas par le SDK App Distribution : il déconnecte le testeur au moindre refus du
 * serveur et redemande alors la connexion à chaque vérification.
 */
object AppUpdate {
    private val config by lazy {
        FirebaseRemoteConfig.getInstance().apply {
            setConfigSettingsAsync(
                FirebaseRemoteConfigSettings.Builder()
                    .setMinimumFetchIntervalInSeconds(15 * 60)
                    .build()
            )
        }
    }

    /** Page de téléchargement si une version plus récente existe, sinon null. */
    private fun availableUrl(): String? =
        config.getString("update_url").takeIf {
            it.startsWith("https://") && config.getLong("latest_version_code") > BuildConfig.VERSION_CODE
        }

    /**
     * La page de téléchargement, puis chaque changement en direct : une version publiée
     * pendant que l'app est ouverte s'affiche aussitôt, sans attendre les 15 minutes.
     */
    fun watch(): Flow<String?> = callbackFlow {
        trySend(availableUrl())
        val listener = config.addOnConfigUpdateListener(object : ConfigUpdateListener {
            override fun onUpdate(configUpdate: ConfigUpdate) {
                config.activate().addOnCompleteListener { trySend(availableUrl()) }
            }
            override fun onError(error: FirebaseRemoteConfigException) {
                Log.w("MurmureUpdate", "annonce en direct indisponible", error)
            }
        })
        refresh()
        trySend(availableUrl())
        awaitClose { listener.remove() }
    }

    /** Hors ligne, on garde simplement la dernière valeur connue. [force] : ignore les 15 minutes. */
    suspend fun refresh(force: Boolean = false) {
        try {
            if (force) config.fetch(0).await()
            config.fetchAndActivate().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("MurmureUpdate", "vérification impossible", e)
        }
    }
}
