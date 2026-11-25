package com.panclone.app.ui.screen.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.panclone.app.App
import com.panclone.app.data.model.QuotaResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SettingsViewModel : ViewModel() {
    private val api = App.instance.api

    private val _quota = MutableStateFlow(QuotaResponse())
    val quota: StateFlow<QuotaResponse> = _quota.asStateFlow()

    /** 主题切换后需要一个状态变化让根 Composable 重组 */
    private val _themeTick = MutableStateFlow(0)
    val themeTick: StateFlow<Int> = _themeTick.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch { _quota.value = api.quota() }
    }

    fun requestRecompose() { _themeTick.value = _themeTick.value + 1 }
}
