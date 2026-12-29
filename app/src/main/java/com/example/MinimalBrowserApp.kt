package com.example

import android.app.Application
import com.example.core.AdBlockerEngine
import com.example.data.BrowserRepository
import com.example.data.VaultStore

class MinimalBrowserApp : Application() {
    lateinit var repository: BrowserRepository
        private set
    lateinit var vaultStore: VaultStore
        private set
    val adBlocker = AdBlockerEngine()

    override fun onCreate() {
        super.onCreate()
        repository = BrowserRepository(this)
        vaultStore = VaultStore(this)
    }
}
