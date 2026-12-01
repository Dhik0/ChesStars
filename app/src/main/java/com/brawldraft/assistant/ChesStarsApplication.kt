package com.brawldraft.assistant

import android.app.Application
import com.brawldraft.assistant.data.meta.MetaRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ChesStarsApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            MetaRepository.create(this@ChesStarsApplication).load()
        }
    }
}
