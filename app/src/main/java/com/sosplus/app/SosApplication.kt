package com.sosplus.app

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.sosplus.app.notifications.NotificationHelper

class SosApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)

        // Push Firebase : actif uniquement si google-services.json est présent.
        val hasFirebaseConfig = resources.getIdentifier("google_app_id", "string", packageName) != 0
        if (hasFirebaseConfig) {
            try {
                FirebaseApp.initializeApp(this)
                FirebaseMessaging.getInstance().subscribeToTopic("sos-plus")
                    .addOnCompleteListener { task ->
                        Log.d("SosPush", "Abonnement au thème sos-plus : ${task.isSuccessful}")
                    }
            } catch (e: Exception) {
                Log.w("SosPush", "Initialisation Firebase impossible", e)
            }
        }
    }
}
