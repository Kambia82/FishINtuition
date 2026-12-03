package com.fishintuition.app

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

class FishIntuitionApp : Application() {
    override fun onCreate() {
        super.onCreate()
        installAppCheck()
    }

    /**
     * Firebase starts automatically when app/google-services.json is present.
     * Without it (e.g. a build before the file is added) the app still runs:
     * Firebase features are simply off, and nothing pretends otherwise.
     */
    private fun installAppCheck() {
        if (FirebaseApp.getApps(this).isEmpty()) {
            Log.w(TAG, "No google-services.json: Firebase and App Check are off in this build.")
            return
        }
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            if (BuildConfig.DEBUG) DebugAppCheckProviderFactory.getInstance()
            else PlayIntegrityAppCheckProviderFactory.getInstance()
        )
    }

    private companion object {
        const val TAG = "FishINtuition"
    }
}
