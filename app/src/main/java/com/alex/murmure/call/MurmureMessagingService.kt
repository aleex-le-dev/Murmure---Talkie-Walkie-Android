package com.alex.murmure.call

import androidx.core.app.NotificationManagerCompat
import com.alex.murmure.data.UserRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Reçoit les notifications push Firebase (FCM). Quand quelqu'un t'appelle, une
 * Cloud Function envoie un message « incoming_call » qui réveille l'app même si
 * elle était fermée, démarre le service et affiche l'appel entrant.
 */
class MurmureMessagingService : FirebaseMessagingService() {

    private val scope = CoroutineScope(Dispatchers.IO)

    /** Le jeton change parfois ; on le resauvegarde pour rester joignable. */
    override fun onNewToken(token: String) {
        if (FirebaseAuth.getInstance().currentUser != null) {
            scope.launch { runCatching { UserRepository().updateFcmToken(token) } }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val type = message.data["type"]
        if (type == "incoming_call") {
            Notifications.ensureChannels(this)
            val callerPseudo = message.data["callerPseudo"] ?: "quelqu'un"

            // Démarre le service : il écoute Firestore, récupère l'offre et met
            // l'app en état « appel entrant » (prête à répondre).
            CallService.start(this)

            // Affiche tout de suite une notification d'appel entrant.
            if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                NotificationManagerCompat.from(this)
                    .notify(Notifications.NOTIF_INCOMING, Notifications.incoming(this, callerPseudo))
            }
        }
    }
}
