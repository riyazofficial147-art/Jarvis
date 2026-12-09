package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_prefs")

enum class LanguageMode(val code: String, val label: String, val shortLabel: String) {
    BILINGUAL_AUTO("auto", "English + தமிழ் (Auto)", "EN/த"),
    ENGLISH_IN("en-IN", "Indian English", "EN-IN"),
    TAMIL_IN("ta-IN", "தமிழ் (Tamil)", "தமிழ்")
}

enum class RoboticVoiceProfile(
    val id: String,
    val label: String,
    val subtitle: String,
    val defaultPitch: Float,
    val defaultRate: Float
) {
    JARVIS_CYBER(
        id = "jarvis_cyber",
        label = "J.A.R.V.I.S. Male",
        subtitle = "Deep male metallic robotic AI",
        defaultPitch = 0.68f,
        defaultRate = 1.03f
    ),
    DEEP_MECH(
        id = "deep_mech",
        label = "Deep Mech Male",
        subtitle = "Heavy titanium synthetic bass",
        defaultPitch = 0.56f,
        defaultRate = 0.94f
    ),
    TACTICAL_AI(
        id = "tactical_ai",
        label = "Tactical Male",
        subtitle = "Crisp cybernetic HUD cadence",
        defaultPitch = 0.76f,
        defaultRate = 1.12f
    ),
    CRISP_NATURAL(
        id = "crisp_natural",
        label = "Male Neural",
        subtitle = "Clean deep male AI speech",
        defaultPitch = 0.84f,
        defaultRate = 1.00f
    )
}

data class JarvisSettings(
    val languageMode: LanguageMode = LanguageMode.BILINGUAL_AUTO,
    val voiceProfile: RoboticVoiceProfile = RoboticVoiceProfile.JARVIS_CYBER,
    val voicePitch: Float = RoboticVoiceProfile.JARVIS_CYBER.defaultPitch,
    val voiceRate: Float = RoboticVoiceProfile.JARVIS_CYBER.defaultRate,
    val autoSpeak: Boolean = true,
    val roboticSfxEnabled: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val userTitle: String = "Boss"
)

class JarvisPreferencesRepository(private val context: Context) {

    private object Keys {
        val LANGUAGE_MODE = stringPreferencesKey("language_mode")
        val VOICE_PROFILE = stringPreferencesKey("voice_profile")
        val VOICE_PITCH = floatPreferencesKey("voice_pitch")
        val VOICE_RATE = floatPreferencesKey("voice_rate")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val ROBOTIC_SFX = booleanPreferencesKey("robotic_sfx")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val USER_TITLE = stringPreferencesKey("user_title")
    }

    val settingsFlow: Flow<JarvisSettings> = context.jarvisDataStore.data.map { prefs ->
        val lang = LanguageMode.entries.firstOrNull {
            it.code == prefs[Keys.LANGUAGE_MODE]
        } ?: LanguageMode.BILINGUAL_AUTO

        val profile = RoboticVoiceProfile.entries.firstOrNull {
            it.id == prefs[Keys.VOICE_PROFILE]
        } ?: RoboticVoiceProfile.JARVIS_CYBER

        JarvisSettings(
            languageMode = lang,
            voiceProfile = profile,
            voicePitch = prefs[Keys.VOICE_PITCH] ?: profile.defaultPitch,
            voiceRate = prefs[Keys.VOICE_RATE] ?: profile.defaultRate,
            autoSpeak = prefs[Keys.AUTO_SPEAK] ?: true,
            roboticSfxEnabled = prefs[Keys.ROBOTIC_SFX] ?: true,
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            userTitle = prefs[Keys.USER_TITLE]?.takeIf { it.isNotBlank() } ?: "Boss"
        )
    }

    suspend fun setLanguageMode(mode: LanguageMode) {
        context.jarvisDataStore.edit { it[Keys.LANGUAGE_MODE] = mode.code }
    }

    suspend fun setVoiceProfile(profile: RoboticVoiceProfile) {
        context.jarvisDataStore.edit {
            it[Keys.VOICE_PROFILE] = profile.id
            it[Keys.VOICE_PITCH] = profile.defaultPitch
            it[Keys.VOICE_RATE] = profile.defaultRate
        }
    }

    suspend fun setVoicePitch(pitch: Float) {
        context.jarvisDataStore.edit { it[Keys.VOICE_PITCH] = pitch.coerceIn(0.5f, 1.4f) }
    }

    suspend fun setVoiceRate(rate: Float) {
        context.jarvisDataStore.edit { it[Keys.VOICE_RATE] = rate.coerceIn(0.7f, 1.5f) }
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun setRoboticSfx(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.ROBOTIC_SFX] = enabled }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }
}
