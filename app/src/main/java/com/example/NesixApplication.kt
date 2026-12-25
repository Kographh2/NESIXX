package com.example

import android.app.Application
import com.example.core.NetworkMonitor
import com.example.data.local.NesixDatabase
import com.example.data.prefs.SettingsDataStore
import com.example.data.repository.DownloadRepository
import com.example.data.repository.FirestoreRepository
import com.example.data.repository.LyricsRepository
import com.example.data.repository.MusicCatalogRepository
import com.example.data.repository.MusicRepositoryImpl
import com.example.domain.repository.MusicRepository
import com.example.service.NesixPlaybackController
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(app: Application) {
    val database = NesixDatabase.getInstance(app)
    val settingsDataStore = SettingsDataStore(app)
    val networkMonitor = NetworkMonitor(app)
    val musicRepository: MusicRepository = MusicRepositoryImpl(
        initialBaseUrl = BuildConfig.NESIX_API_BASE_URL,
        readCachedHomeJson = { settingsDataStore.readCachedHomeJson() },
        writeCachedHomeJson = { settingsDataStore.writeCachedHomeJson(it) },
        regionProvider = {
            java.util.Locale.getDefault().country.uppercase(java.util.Locale.US).takeIf { it.length == 2 }
                ?: BuildConfig.NESIX_DEFAULT_REGION
        },
        langProvider = {
            java.util.Locale.getDefault().language.lowercase(java.util.Locale.US).takeIf { it.length == 2 }
                ?: BuildConfig.NESIX_DEFAULT_LANG
        }
    )
    val catalogRepository = MusicCatalogRepository()
    val lyricsRepository = LyricsRepository(database.nesixDao(), musicRepository)
    val firestoreRepository = FirestoreRepository(
        FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
    )
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val downloadRepository = DownloadRepository(app, database.nesixDao()) { track, bytes ->
        bgScope.launch {
            firestoreRepository.recordDownloadMeta(track, bytes)
        }
    }
    val playbackController = NesixPlaybackController(app)
}

class NesixApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(this)
        }
        container = AppContainer(this)
    }
}
