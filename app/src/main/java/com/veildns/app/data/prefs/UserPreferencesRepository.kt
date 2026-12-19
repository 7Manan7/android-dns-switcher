package com.veildns.app.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.veildns.app.data.catalog.BuiltInProviders
import com.veildns.app.data.model.ProtocolMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class UserPreferences(
    val selectedProviderId: String = BuiltInProviders.DEFAULT_PROVIDER_ID,
    val protocolMode: ProtocolMode = ProtocolMode.DOH,
    val bypassedPackages: Set<String> = emptySet(),
    val startOnBoot: Boolean = false,
    val autoPauseOnCaptivePortal: Boolean = true,
    val dynamicColorEnabled: Boolean = false,
    val queryLogEnabled: Boolean = false,
    val privateDnsBannerDismissed: Boolean = false,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val SELECTED_PROVIDER_ID = stringPreferencesKey("selected_provider_id")
        val PROTOCOL_MODE = stringPreferencesKey("protocol_mode")
        val BYPASSED_PACKAGES = stringSetPreferencesKey("bypassed_packages")
        val START_ON_BOOT = booleanPreferencesKey("start_on_boot")
        val AUTO_PAUSE_CAPTIVE_PORTAL = booleanPreferencesKey("auto_pause_captive_portal")
        val DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val QUERY_LOG_ENABLED = booleanPreferencesKey("query_log_enabled")
        val PRIVATE_DNS_BANNER_DISMISSED = booleanPreferencesKey("private_dns_banner_dismissed")
    }

    val preferences: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val modeName = prefs[Keys.PROTOCOL_MODE] ?: ProtocolMode.DOH.name
            val mode = ProtocolMode.entries.firstOrNull { it.name == modeName } ?: ProtocolMode.DOH
            UserPreferences(
                selectedProviderId = prefs[Keys.SELECTED_PROVIDER_ID]
                    ?: BuiltInProviders.DEFAULT_PROVIDER_ID,
                protocolMode = mode,
                bypassedPackages = prefs[Keys.BYPASSED_PACKAGES] ?: emptySet(),
                startOnBoot = prefs[Keys.START_ON_BOOT] ?: false,
                autoPauseOnCaptivePortal = prefs[Keys.AUTO_PAUSE_CAPTIVE_PORTAL] ?: true,
                dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR_ENABLED] ?: false,
                queryLogEnabled = prefs[Keys.QUERY_LOG_ENABLED] ?: false,
                privateDnsBannerDismissed = prefs[Keys.PRIVATE_DNS_BANNER_DISMISSED] ?: false,
            )
        }

    suspend fun snapshot(): UserPreferences = preferences.first()

    suspend fun setSelectedProviderId(id: String) {
        dataStore.edit { it[Keys.SELECTED_PROVIDER_ID] = id }
    }

    suspend fun setProtocolMode(mode: ProtocolMode) {
        dataStore.edit { it[Keys.PROTOCOL_MODE] = mode.name }
    }

    suspend fun toggleBypassedPackage(packageName: String, bypassed: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.BYPASSED_PACKAGES] ?: emptySet()
            prefs[Keys.BYPASSED_PACKAGES] = if (bypassed) current + packageName else current - packageName
        }
    }

    suspend fun setStartOnBoot(enabled: Boolean) {
        dataStore.edit { it[Keys.START_ON_BOOT] = enabled }
    }

    suspend fun setAutoPauseOnCaptivePortal(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_PAUSE_CAPTIVE_PORTAL] = enabled }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_COLOR_ENABLED] = enabled }
    }

    suspend fun setQueryLogEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.QUERY_LOG_ENABLED] = enabled }
    }

    suspend fun setPrivateDnsBannerDismissed(dismissed: Boolean) {
        dataStore.edit { it[Keys.PRIVATE_DNS_BANNER_DISMISSED] = dismissed }
    }
}
