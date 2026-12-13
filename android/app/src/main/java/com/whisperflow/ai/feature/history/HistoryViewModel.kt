package com.whisperflow.ai.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.whisperflow.ai.data.db.DictationDao
import com.whisperflow.ai.data.db.DictationEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val dao: DictationDao,
) : ViewModel() {

    val items: StateFlow<List<DictationEntity>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(id: Long) {
        viewModelScope.launch { dao.delete(id) }
    }

    fun clear() {
        viewModelScope.launch { dao.clear() }
    }
}
