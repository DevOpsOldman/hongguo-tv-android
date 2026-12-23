package com.yellowcow.hongguotv

import android.app.Application
import com.yellowcow.hongguotv.data.local.AppDatabase
import com.yellowcow.hongguotv.data.repo.LibraryRepository
import com.yellowcow.hongguotv.engine.EngineRegistry
import com.yellowcow.hongguotv.engine.NasHongguoEngine
import com.yellowcow.hongguotv.net.NasHongguoClient

class HongguoTvApp : Application() {
    val writes = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    lateinit var engines: EngineRegistry
        private set
    lateinit var library: LibraryRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val db = AppDatabase.get(this)
        library = LibraryRepository(db.historyDao(), db.favoriteDao())
        val nasUrl = getString(R.string.nas_hongguo_base_url).trim()
        val nas = if (nasUrl.isNotEmpty()) {
            NasHongguoEngine(NasHongguoClient(nasUrl))
        } else {
            null
        }
        engines = EngineRegistry(this, nas = nas)
    }
}