package com.veildns.app.ui.settings

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veildns.app.data.local.QueryLogDao
import com.veildns.app.data.model.ConnectionState
import com.veildns.app.data.model.ProtocolMode
import com.veildns.app.data.model.QueryLogEntry
import com.veildns.app.data.prefs.UserPreferences
import com.veildns.app.data.prefs.UserPreferencesRepository
import com.veildns.app.vpn.DnsVpnService
import com.veildns.app.vpn.VpnStateHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LaunchableApp(
    val packageName: String,
    val label: String,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsRepository: UserPreferencesRepository,
    private val stateHolder: VpnStateHolder,
    private val queryLogDao: QueryLogDao,
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = prefsRepository.preferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserPreferences(),
    )

    val queryLogs: StateFlow<List<QueryLogEntry>> = queryLogDao.observeRecent(200).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    private val _installedApps = MutableStateFlow<List<LaunchableApp>>(emptyList())
    val installedApps: StateFlow<List<LaunchableApp>> = _installedApps.asStateFlow()

    fun loadLaunchableApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val apps = runCatching {
                pm.queryIntentActivities(mainIntent, 0)
                    .mapNotNull { resolveInfo ->
                        val pkg = resolveInfo.activityInfo?.packageName ?: return@mapNotNull null
                        if (pkg == context.packageName) return@mapNotNull null
                        val label = resolveInfo.loadLabel(pm)?.toString()?.trim()
                            ?.takeIf { it.isNotEmpty() } ?: pkg
                        LaunchableApp(packageName = pkg, label = label)
                    }
                    .distinctBy { it.packageName }
                    .sortedBy { it.label.lowercase() }
            }.getOrDefault(emptyList())
            _installedApps.value = apps
        }
    }

    fun setProtocolMode(mode: ProtocolMode) {
        viewModelScope.launch {
            prefsRepository.setProtocolMode(mode)
            reconfigureIfActive()
        }
    }

    fun toggleBypassedPackage(packageName: String, bypassed: Boolean) {
        viewModelScope.launch {
            prefsRepository.toggleBypassedPackage(packageName, bypassed)
            reconfigureIfActive()
        }
    }

    fun setStartOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setStartOnBoot(enabled)
        }
    }

    fun setAutoPauseOnCaptivePortal(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setAutoPauseOnCaptivePortal(enabled)
            reconfigureIfActive()
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setDynamicColorEnabled(enabled)
        }
    }

    fun setQueryLogEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setQueryLogEnabled(enabled)
            reconfigureIfActive()
        }
    }

    fun clearQueryLogs() {
        viewModelScope.launch {
            queryLogDao.clearAll()
        }
    }

    private fun reconfigureIfActive() {
        val current = stateHolder.connectionState.value
        if (current is ConnectionState.Connected || current is ConnectionState.Connecting) {
            DnsVpnService.reconfigure(context)
        }
    }
}
