package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.game.CarryRule
import com.example.game.ControlPolicy
import com.example.game.GameSettings
import com.example.game.GroupMode
import com.example.game.LocalMatchHistoryEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.cafeDataStore by preferencesDataStore(name = "awraq_al_maqha_prefs")

class LocalPreferencesStore(private val context: Context) {

    private object Keys {
        val GROUP_MODE = stringPreferencesKey("group_mode")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val HAND_SIZE = intPreferencesKey("hand_size")
        val TOTAL_ROUNDS = intPreferencesKey("total_rounds")
        val CARRY_RULE = stringPreferencesKey("carry_rule")
        val FLIP_DURATION_MS = intPreferencesKey("flip_duration_ms")
        val SOUND_VOLUME = floatPreferencesKey("sound_volume")
        val CONTROL_POLICY = stringPreferencesKey("control_policy")
        val PLAYER_NAME = stringPreferencesKey("player_name")
        val MATCH_HISTORY_JSON = stringPreferencesKey("match_history_json")
    }

    val settingsFlow: Flow<GameSettings> = context.cafeDataStore.data.map { prefs ->
        val groupMode = enumValues<GroupMode>().firstOrNull { it.name == prefs[Keys.GROUP_MODE] }
            ?: GroupMode.THREE
        val carryRule = enumValues<CarryRule>().firstOrNull { it.name == prefs[Keys.CARRY_RULE] }
            ?: CarryRule.ACCUMULATE
        val controlPolicy = enumValues<ControlPolicy>().firstOrNull { it.name == prefs[Keys.CONTROL_POLICY] }
            ?: ControlPolicy.HOST
        val handSize = prefs[Keys.HAND_SIZE]?.takeIf { it in listOf(6, 8, 12) } ?: 8
        val totalRounds = prefs[Keys.TOTAL_ROUNDS] ?: 8
        GameSettings(
            groupMode = groupMode,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            handSize = handSize,
            totalRounds = totalRounds,
            carryRule = carryRule,
            flipDurationMs = (prefs[Keys.FLIP_DURATION_MS] ?: 0).coerceIn(0, 900),
            soundVolume = (prefs[Keys.SOUND_VOLUME] ?: 1.0f).coerceIn(0f, 1f),
            controlPolicy = controlPolicy
        )
    }

    val playerNameFlow: Flow<String> = context.cafeDataStore.data.map { prefs ->
        prefs[Keys.PLAYER_NAME]?.takeIf { it.isNotBlank() } ?: "لاعب"
    }

    val matchHistoryFlow: Flow<List<LocalMatchHistoryEntry>> = context.cafeDataStore.data.map { prefs ->
        parseHistory(prefs[Keys.MATCH_HISTORY_JSON])
    }

    suspend fun saveSettings(settings: GameSettings) {
        context.cafeDataStore.edit { prefs ->
            prefs[Keys.GROUP_MODE] = settings.groupMode.name
            prefs[Keys.DARK_THEME] = settings.darkTheme
            prefs[Keys.HAND_SIZE] = settings.handSize
            prefs[Keys.TOTAL_ROUNDS] = settings.totalRounds
            prefs[Keys.CARRY_RULE] = settings.carryRule.name
            prefs[Keys.FLIP_DURATION_MS] = settings.flipDurationMs
            prefs[Keys.SOUND_VOLUME] = settings.soundVolume
            prefs[Keys.CONTROL_POLICY] = settings.controlPolicy.name
        }
    }

    suspend fun saveDarkTheme(darkTheme: Boolean) {
        context.cafeDataStore.edit { it[Keys.DARK_THEME] = darkTheme }
    }

    suspend fun saveSoundVolume(volume: Float) {
        context.cafeDataStore.edit { it[Keys.SOUND_VOLUME] = volume.coerceIn(0f, 1f) }
    }

    suspend fun savePlayerName(name: String) {
        val cleaned = name.trim().take(24)
        if (cleaned.isNotBlank()) {
            context.cafeDataStore.edit { it[Keys.PLAYER_NAME] = cleaned }
        }
    }

    suspend fun appendMatchHistory(entry: LocalMatchHistoryEntry) {
        context.cafeDataStore.edit { prefs ->
            val current = parseHistory(prefs[Keys.MATCH_HISTORY_JSON]).toMutableList()
            current.add(0, entry)
            val trimmed = current.take(40)
            val arr = JSONArray()
            trimmed.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("modeName", item.modeName)
                        put("groupModeName", item.groupModeName)
                        put("winnerLabel", item.winnerLabel)
                        put("roundsPlayed", item.roundsPlayed)
                        put("timestampMillis", item.timestampMillis)
                    }
                )
            }
            prefs[Keys.MATCH_HISTORY_JSON] = arr.toString()
        }
    }

    suspend fun clearMatchHistory() {
        context.cafeDataStore.edit { it.remove(Keys.MATCH_HISTORY_JSON) }
    }

    private fun parseHistory(json: String?): List<LocalMatchHistoryEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                LocalMatchHistoryEntry(
                    id = obj.optString("id"),
                    modeName = obj.optString("modeName"),
                    groupModeName = obj.optString("groupModeName"),
                    winnerLabel = obj.optString("winnerLabel"),
                    roundsPlayed = obj.optInt("roundsPlayed"),
                    timestampMillis = obj.optLong("timestampMillis")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
