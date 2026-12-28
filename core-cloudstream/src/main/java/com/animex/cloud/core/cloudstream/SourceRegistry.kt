package com.animex.cloud.core.cloudstream

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class SourceRegistry {
    private val _sources = MutableStateFlow<Map<String, SourceWrapper>>(emptyMap())
    val sources: StateFlow<Map<String, SourceWrapper>> = _sources.asStateFlow()

    fun register(source: SourceWrapper) {
        _sources.update { it + (source.providerName to source) }
    }

    fun unregister(providerName: String) {
        _sources.update { it - providerName }
    }

    fun unregisterPlugin(pluginId: String) {
        _sources.update { current -> current.filterValues { it.pluginId != pluginId } }
    }

    fun clear() {
        _sources.value = emptyMap()
    }
}
