package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.AudioQuality
import com.example.domain.EqualizerSettings
import com.example.domain.LanguageMode
import com.example.domain.LyricsAlignment
import com.example.domain.LyricsAnimStyle
import com.example.domain.LyricsDisplaySettings
import com.example.domain.NavbarSettings
import com.example.domain.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map

private val Context.nesixDataStore: DataStore<Preferences> by preferencesDataStore(name = "nesix_settings")

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val languageMode: LanguageMode = LanguageMode.SYSTEM,
    val crossfadeSeconds: Int = 0,
    val audioQuality: AudioQuality = AudioQuality.HIGH,
    val biometricLockEnabled: Boolean = false,
    val navbar: NavbarSettings = NavbarSettings(),
    val lyrics: LyricsDisplaySettings = LyricsDisplaySettings(),
    val equalizer: EqualizerSettings = EqualizerSettings(),
    val recentSearches: List<String> = emptyList(),
    val backendApiBaseUrl: String = ""
)

class SettingsDataStore(private val context: Context) {
    private val ds = context.applicationContext.nesixDataStore

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val LANG = stringPreferencesKey("language_mode")
        val CROSSFADE = intPreferencesKey("crossfade_sec")
        val QUALITY = stringPreferencesKey("audio_quality")
        val BIOMETRIC = booleanPreferencesKey("biometric_lock")

        val NAV_FLOATING = booleanPreferencesKey("nav_floating")
        val NAV_COMPACT = booleanPreferencesKey("nav_compact")
        val NAV_LABELS = booleanPreferencesKey("nav_labels")
        val NAV_HAPTICS = booleanPreferencesKey("nav_haptics")
        val NAV_REDUCED_MOTION = booleanPreferencesKey("nav_reduced_motion")

        val LYR_FONT_SIZE = floatPreferencesKey("lyr_font_size")
        val LYR_ALIGN = stringPreferencesKey("lyr_align")
        val LYR_ANIM = stringPreferencesKey("lyr_anim")
        val LYR_KARAOKE = booleanPreferencesKey("lyr_karaoke")
        val LYR_OFFSET = longPreferencesKey("lyr_offset")
        val LYR_LS_ENABLED = booleanPreferencesKey("lyr_ls_enabled")
        val LYR_LS_CURRENT = booleanPreferencesKey("lyr_ls_current")
        val LYR_LS_NEXT = booleanPreferencesKey("lyr_ls_next")
        val LYR_LS_INFO = booleanPreferencesKey("lyr_ls_info")
        val LYR_LS_HIDE_SECURE = booleanPreferencesKey("lyr_ls_hide_secure")

        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS = stringPreferencesKey("eq_bands")
        val EQ_BASS = intPreferencesKey("eq_bass")
        val EQ_VIRT = intPreferencesKey("eq_virt")

        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        val BACKEND_API_URL = stringPreferencesKey("backend_api_url")
        val CACHED_HOME_JSON = stringPreferencesKey("cached_home_json")
    }

    val preferencesFlow: Flow<AppPreferences> = ds.data.map { p ->
        val theme = enumValues<ThemeMode>().firstOrNull { it.name == p[Keys.THEME] } ?: ThemeMode.SYSTEM
        val lang = enumValues<LanguageMode>().firstOrNull { it.name == p[Keys.LANG] } ?: LanguageMode.SYSTEM
        val quality = enumValues<AudioQuality>().firstOrNull { it.name == p[Keys.QUALITY] } ?: AudioQuality.HIGH
        val align = enumValues<LyricsAlignment>().firstOrNull { it.name == p[Keys.LYR_ALIGN] } ?: LyricsAlignment.LEFT
        val anim = enumValues<LyricsAnimStyle>().firstOrNull { it.name == p[Keys.LYR_ANIM] } ?: LyricsAnimStyle.KARAOKE
        val bands = p[Keys.EQ_BANDS]?.split(",")?.mapNotNull { it.toIntOrNull() } ?: emptyList()
        val recent = p[Keys.RECENT_SEARCHES]?.split("||")?.filter { it.isNotBlank() } ?: emptyList()

        AppPreferences(
            themeMode = theme,
            languageMode = lang,
            crossfadeSeconds = p[Keys.CROSSFADE] ?: 0,
            audioQuality = quality,
            biometricLockEnabled = p[Keys.BIOMETRIC] ?: false,
            navbar = NavbarSettings(
                floating = p[Keys.NAV_FLOATING] ?: true,
                compact = p[Keys.NAV_COMPACT] ?: false,
                showLabels = p[Keys.NAV_LABELS] ?: true,
                haptics = p[Keys.NAV_HAPTICS] ?: true,
                reducedMotion = p[Keys.NAV_REDUCED_MOTION] ?: false
            ),
            lyrics = LyricsDisplaySettings(
                fontSizeSp = p[Keys.LYR_FONT_SIZE] ?: 24f,
                alignment = align,
                animStyle = anim,
                karaokeMode = p[Keys.LYR_KARAOKE] ?: true,
                offsetMs = p[Keys.LYR_OFFSET] ?: 0L,
                lockscreenEnabled = p[Keys.LYR_LS_ENABLED] ?: true,
                showCurrentLine = p[Keys.LYR_LS_CURRENT] ?: true,
                showNextLine = p[Keys.LYR_LS_NEXT] ?: true,
                showTrackInfo = p[Keys.LYR_LS_INFO] ?: true,
                hideOnSecureLockscreen = p[Keys.LYR_LS_HIDE_SECURE] ?: false
            ),
            equalizer = EqualizerSettings(
                enabled = p[Keys.EQ_ENABLED] ?: false,
                presetName = p[Keys.EQ_PRESET] ?: "Flat",
                bandLevelsMb = bands,
                bassBoostStrength = p[Keys.EQ_BASS] ?: 0,
                virtualizerStrength = p[Keys.EQ_VIRT] ?: 0
            ),
            recentSearches = recent,
            backendApiBaseUrl = p[Keys.BACKEND_API_URL].orEmpty()
        )
    }

    suspend fun setTheme(mode: ThemeMode) = ds.edit { it[Keys.THEME] = mode.name }
    suspend fun setLanguage(mode: LanguageMode) = ds.edit { it[Keys.LANG] = mode.name }
    suspend fun setCrossfadeSeconds(seconds: Int) = ds.edit { it[Keys.CROSSFADE] = seconds.coerceIn(0, 12) }
    suspend fun setAudioQuality(quality: AudioQuality) = ds.edit { it[Keys.QUALITY] = quality.name }
    suspend fun setBiometricLock(enabled: Boolean) = ds.edit { it[Keys.BIOMETRIC] = enabled }

    suspend fun updateNavbar(settings: NavbarSettings) = ds.edit {
        it[Keys.NAV_FLOATING] = settings.floating
        it[Keys.NAV_COMPACT] = settings.compact
        it[Keys.NAV_LABELS] = settings.showLabels
        it[Keys.NAV_HAPTICS] = settings.haptics
        it[Keys.NAV_REDUCED_MOTION] = settings.reducedMotion
    }

    suspend fun updateLyrics(settings: LyricsDisplaySettings) = ds.edit {
        it[Keys.LYR_FONT_SIZE] = settings.fontSizeSp.coerceIn(16f, 36f)
        it[Keys.LYR_ALIGN] = settings.alignment.name
        it[Keys.LYR_ANIM] = settings.animStyle.name
        it[Keys.LYR_KARAOKE] = settings.karaokeMode
        it[Keys.LYR_OFFSET] = settings.offsetMs.coerceIn(-5000L, 5000L)
        it[Keys.LYR_LS_ENABLED] = settings.lockscreenEnabled
        it[Keys.LYR_LS_CURRENT] = settings.showCurrentLine
        it[Keys.LYR_LS_NEXT] = settings.showNextLine
        it[Keys.LYR_LS_INFO] = settings.showTrackInfo
        it[Keys.LYR_LS_HIDE_SECURE] = settings.hideOnSecureLockscreen
    }

    suspend fun updateEqualizer(settings: EqualizerSettings) = ds.edit {
        it[Keys.EQ_ENABLED] = settings.enabled
        it[Keys.EQ_PRESET] = settings.presetName
        it[Keys.EQ_BANDS] = settings.bandLevelsMb.joinToString(",")
        it[Keys.EQ_BASS] = settings.bassBoostStrength.coerceIn(0, 1000)
        it[Keys.EQ_VIRT] = settings.virtualizerStrength.coerceIn(0, 1000)
    }

    suspend fun addRecentSearch(query: String) = ds.edit {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@edit
        val existing = it[Keys.RECENT_SEARCHES]?.split("||")?.filter { s -> s.isNotBlank() && !s.equals(trimmed, true) } ?: emptyList()
        it[Keys.RECENT_SEARCHES] = (listOf(trimmed) + existing).take(8).joinToString("||")
    }

    suspend fun clearRecentSearches() = ds.edit { it.remove(Keys.RECENT_SEARCHES) }

    suspend fun setBackendApiBaseUrl(url: String) = ds.edit {
        it[Keys.BACKEND_API_URL] = url.trim()
    }

    suspend fun readCachedHomeJson(): String? = ds.data.map { it[Keys.CACHED_HOME_JSON] }.firstOrNull()

    suspend fun writeCachedHomeJson(json: String) = ds.edit {
        it[Keys.CACHED_HOME_JSON] = json
    }
}
