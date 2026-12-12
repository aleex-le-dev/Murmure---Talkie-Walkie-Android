package com.alex.murmure.data

import android.util.Log
import com.alex.murmure.BuildConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import kotlinx.coroutines.CancellationException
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
    fun availableUrl(): String? =
        config.getString("update_url").takeIf {
            it.startsWith("https://") && config.getLong("latest_version_code") > BuildConfig.VERSION_CODE
        }

    /** Hors ligne, on garde simplement la dernière valeur connue. */
    suspend fun refresh() {
        try {
            config.fetchAndActivate().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("MurmureUpdate", "vérification impossible", e)
        }
    }
}
