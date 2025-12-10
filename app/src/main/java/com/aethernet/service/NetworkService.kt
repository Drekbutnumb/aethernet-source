package com.aethernet.network.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import timber.log.Timber

class NetworkService : Service() {

    override fun onCreate() {
        super.onCreate()
        Timber.d("NetworkService created")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Timber.d("NetworkService started")
        return START_STICKY
    }

    override fun onDestroy() {
        Timber.d("NetworkService destroyed")
        super.onDestroy()
    }
}