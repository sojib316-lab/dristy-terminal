package com.example

import android.app.Application
import com.example.di.AppContainer
import com.example.ssh.BouncyCastleInitializer

class DristyApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Note: Firebase App Check is intentionally initialized in MainActivity.onCreate()
        // with the launch Intent so debug tokens can be extracted safely.
        BouncyCastleInitializer.ensureInitialized()
        container = AppContainer(this)
    }
}
