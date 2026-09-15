package com.alpwarestudio.scalelink.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.alpwarestudio.scalelink.data.LanguageMode
import com.alpwarestudio.scalelink.data.ThemeMode
import com.alpwarestudio.scalelink.di.AppContainer
import com.alpwarestudio.scalelink.model.ScaleCapabilities
import com.alpwarestudio.scalelink.model.ScaleDevice
import com.alpwarestudio.scalelink.scale.MeasureState

data class AppUiState(
    val automaticSync: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val languageMode: LanguageMode = LanguageMode.SYSTEM,
    val savedScale: ScaleDevice? = null,
    val scanResults: List<ScaleDevice> = emptyList(),
    val measureState: MeasureState = MeasureState.Idle,
    val bluetoothEnabled: Boolean = false,
)

class MainViewModel(private val c: AppContainer) : ViewModel() {
    val companionAssociationRequests = c.automaticSyncManager.associationRequests
    init {
        viewModelScope.launch { c.automaticSyncManager.restoreIfEnabled() }
    }
    val state = combine(
        c.settingsRepository.settings,
        c.scaleRepository.scanResults,
        c.scaleRepository.measureState,
        c.bluetoothStateMonitor.enabled,
    ) { s, scan, measure, bluetoothEnabled ->
        AppUiState(
            automaticSync = s.automaticSync,
            themeMode = s.themeMode,
            languageMode = s.languageMode,
            savedScale = if (s.savedScaleAddress != null && s.savedScaleName != null) c.scaleRepository.savedIdentity(
                s.savedScaleAddress,
                s.savedScaleName
            ) else null,
            scanResults = scan,
            measureState = measure,
            bluetoothEnabled = bluetoothEnabled,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppUiState())

    fun startScan() = c.scaleRepository.startScan()
    fun stopScan() = c.scaleRepository.stopScan()
    fun refresh() = c.bluetoothStateMonitor.refresh()
    fun addScale(device: ScaleDevice) = viewModelScope.launch { c.scaleRepository.add(device) }
    fun forgetScale() = viewModelScope.launch {
        c.automaticSyncManager.forget(state.value.savedScale?.address)
        c.scaleRepository.forget()
    }
    fun measure() = state.value.savedScale?.let(c.scaleRepository::measure)
    fun healthPermissionsFor(device: ScaleDevice?): Set<String> =
        c.healthConnectRepository.permissionsFor(
            device?.let(c.scaleRepository::capabilitiesFor) ?: ScaleCapabilities(weight = true)
        )

    fun setAutomaticSync(v: Boolean) = viewModelScope.launch {
        val device = state.value.savedScale ?: return@launch
        runCatching {
            if (v) c.automaticSyncManager.requestEnable(device)
            else c.automaticSyncManager.disable(device.address)
        }
    }

    fun completeCompanionAssociation() = viewModelScope.launch {
        state.value.savedScale?.address?.let { c.automaticSyncManager.completeAssociation(it) }
    }

    fun setTheme(v: ThemeMode) = viewModelScope.launch { c.settingsRepository.setThemeMode(v) }

    fun setLanguage(v: LanguageMode) = viewModelScope.launch {
        c.settingsRepository.setLanguageMode(v)
        val tag = when (v) {
            LanguageMode.SYSTEM -> ""
            LanguageMode.TURKISH -> "tr"
            LanguageMode.ENGLISH -> "en"
        }
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
    }

    class Factory(private val c: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(c) as T
    }
}
