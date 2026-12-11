package com.ordinirapidi.pos

import android.app.Application
import com.google.firebase.FirebaseApp
import com.ordinirapidi.pos.data.BcvRateProvider
import com.ordinirapidi.pos.data.Firebase

class RestaurantApp : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)
        Firebase.connectEmulatorsIfNeeded()
        BcvRateProvider.startAutoRefresh()
    }
}
