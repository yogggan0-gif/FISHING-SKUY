package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.PlayerSaveData
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.saveDataStore by preferencesDataStore(name = "mancing3d_autosave")

class LocalSaveRepository(private val context: Context) {

    private val saveKey = stringPreferencesKey("player_save_json")

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val adapter = moshi.adapter(PlayerSaveData::class.java)

    suspend fun loadSave(): PlayerSaveData {
        val raw = context.saveDataStore.data.map { prefs -> prefs[saveKey] }.first()
        if (raw.isNullOrBlank()) return PlayerSaveData()
        return try {
            adapter.fromJson(raw) ?: PlayerSaveData()
        } catch (_: Exception) {
            PlayerSaveData()
        }
    }

    suspend fun save(data: PlayerSaveData) {
        val json = adapter.toJson(data.copy(updatedAtEpochMs = System.currentTimeMillis()))
        context.saveDataStore.edit { prefs ->
            prefs[saveKey] = json
        }
    }
}
