package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "five_tools_settings")

/** Persistiert konfigurierte Download-URLs (Bildpaket & Webseiten-Update) via DataStore. */
class SettingsRepository(private val context: Context) {

  companion object {
    const val DEFAULT_IMAGE_PACK_URL =
      "https://github.com/5etools-mirror-3/5etools-img/archive/refs/heads/main.zip"
    const val DEFAULT_SITE_UPDATE_URL =
      "https://github.com/5etools-mirror-3/5etools-src/releases/download/v2.41.4/5etools-v2.41.4.zip"

    private val KEY_IMAGE_PACK_URL = stringPreferencesKey("image_pack_url")
    private val KEY_SITE_UPDATE_URL = stringPreferencesKey("site_update_url")
    private val KEY_LAST_SYNC_INFO = stringPreferencesKey("last_sync_info")
  }

  val imagePackUrl: Flow<String> =
    context.settingsDataStore.data.map { prefs -> prefs[KEY_IMAGE_PACK_URL] ?: DEFAULT_IMAGE_PACK_URL }

  val siteUpdateUrl: Flow<String> =
    context.settingsDataStore.data.map { prefs ->
      prefs[KEY_SITE_UPDATE_URL] ?: DEFAULT_SITE_UPDATE_URL
    }

  val lastSyncInfo: Flow<String?> =
    context.settingsDataStore.data.map { prefs -> prefs[KEY_LAST_SYNC_INFO] }

  suspend fun saveImagePackUrl(url: String) {
    context.settingsDataStore.edit { prefs -> prefs[KEY_IMAGE_PACK_URL] = url.trim() }
  }

  suspend fun saveSiteUpdateUrl(url: String) {
    context.settingsDataStore.edit { prefs -> prefs[KEY_SITE_UPDATE_URL] = url.trim() }
  }

  suspend fun saveLastSyncInfo(info: String) {
    context.settingsDataStore.edit { prefs -> prefs[KEY_LAST_SYNC_INFO] = info }
  }
}
