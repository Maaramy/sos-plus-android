package com.sosplus.app.notifications

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Réception des notifications Push (Firebase Cloud Messaging).
 * Le service reste inactif tant que google-services.json n'est pas ajouté au projet.
 */
class SosFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        // Le jeton sert à cibler l'appareil depuis le serveur d'envoi.
        Log.d(TAG, "Nouveau jeton Push reçu (${token.take(6)}…)")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title
            ?: message.data["title"]
            ?: getString(com.sosplus.app.R.string.app_name)
        val body = message.notification?.body
            ?: message.data["body"]
            ?: getString(com.sosplus.app.R.string.notification_unread_one)
        NotificationHelper.showAlert(this, title, body)
    }

    private companion object {
        const val TAG = "SosPush"
    }
}
