package com.jalankita.app.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pengganti localStorage `jalankita_token` versi web.
 * Token Sanctum non-expiring — 401 dari server berarti token dicabut → clear + re-login.
 */
@Singleton
class TokenStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val token: Flow<String?> = dataStore.data.map { it[KEY_TOKEN] }

    /**
     * Id pemilik sesi. Dipakai memisahkan antrean kiriman per akun: laporan
     * milik akun A tidak boleh terkirim memakai token akun B setelah logout.
     */
    val userId: Flow<String?> = dataStore.data.map { it[KEY_USER_ID] }

    suspend fun save(token: String, userId: String? = null) {
        dataStore.edit {
            it[KEY_TOKEN] = token
            if (userId != null) it[KEY_USER_ID] = userId else it.remove(KEY_USER_ID)
        }
    }

    suspend fun clear() {
        dataStore.edit {
            it.remove(KEY_TOKEN)
            it.remove(KEY_USER_ID)
        }
    }

    /**
     * Simpan pemilik sesi bila belum ada — jalan pembaruan dari versi yang
     * hanya menyimpan token. Tidak pernah menimpa pemilik lain dan tidak mencap
     * apa pun bila token sudah tidak ada (sesi sudah berakhir).
     */
    suspend fun ensureUserId(userId: String) {
        dataStore.edit { prefs ->
            if (prefs[KEY_TOKEN].isNullOrBlank()) return@edit
            if (prefs[KEY_USER_ID].isNullOrBlank()) prefs[KEY_USER_ID] = userId
        }
    }

    companion object {
        private val KEY_TOKEN = stringPreferencesKey("sanctum_token")
        private val KEY_USER_ID = stringPreferencesKey("user_id")
    }
}
