package com.bigfatfish.release.ui.files

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bigfatfish.release.data.local.KeyManager
import com.bigfatfish.release.data.remote.FilesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FileManagerUiState(
    val isLoading: Boolean = false,
    val hasKey: Boolean = false,
    val files: List<FilesApi.UploadedFile> = emptyList(),
    val errorMessage: String = "",
    val deletingId: String = "",
    /** 多选模式 */
    val selectionMode: Boolean = false,
    val selected: Set<String> = emptySet(),
    val batchDeleting: Boolean = false
) {
    val totalBytes: Long get() = files.sumOf { it.bytes }

    val quotaHint: String
        get() = "账号配额 25 GiB / 10000 个文件；列表按上传时间倒序，最多显示最近 100 个；原始文件与解析结果不支持下载"

    val allSelected: Boolean get() = files.isNotEmpty() && selected.size >= files.size

    val canDeleteSelected: Boolean get() = selected.isNotEmpty() && !batchDeleting
}

/**
 * 已上传文件管理：官方 Files API 的文件归属账号，所有 Key 共享。
 *
 * 用途：附件在历史会话里只保存 file_id，用户需要一个地方确认"到底传了什么、占了多少空间"，
 * 并在不需要时删除（官方有 25 GiB / 10000 个文件上限，且解析结果不可下载）。
 */
class FileManagerViewModel(application: Application) : AndroidViewModel(application) {

    private val context: Context get() = getApplication<Application>().applicationContext

    private val _uiState = MutableStateFlow(FileManagerUiState())
    val uiState: StateFlow<FileManagerUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = "") }
            val key = withContext(Dispatchers.IO) { KeyManager.getCurrentKey(context) }
            if (key.isEmpty()) {
                _uiState.update {
                    it.copy(isLoading = false, hasKey = false, files = emptyList(), selected = emptySet())
                }
                return@launch
            }
            try {
                val files = FilesApi.list(key)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        hasKey = true,
                        files = files.sortedByDescending { file -> file.created_at },
                        errorMessage = "",
                        selected = emptySet()
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        hasKey = true,
                        errorMessage = e.message ?: "获取文件列表失败"
                    )
                }
            }
        }
    }

    // ===================== 多选 =====================

    fun toggleSelectionMode() {
        _uiState.update {
            it.copy(selectionMode = !it.selectionMode, selected = emptySet())
        }
    }

    fun toggleSelected(id: String) {
        _uiState.update { state ->
            val next = if (id in state.selected) state.selected - id else state.selected + id
            state.copy(selected = next)
        }
    }

    fun toggleSelectAll() {
        _uiState.update { state ->
            if (state.allSelected) {
                state.copy(selected = emptySet())
            } else {
                state.copy(selected = state.files.map { it.id }.toSet())
            }
        }
    }

    // ===================== 删除 =====================

    fun delete(file: FilesApi.UploadedFile) {
        viewModelScope.launch {
            val key = withContext(Dispatchers.IO) { KeyManager.getCurrentKey(context) }
            if (key.isEmpty()) {
                toast("请先在首页绑定 API Key")
                return@launch
            }
            _uiState.update { it.copy(deletingId = file.id) }
            try {
                FilesApi.delete(key, file.id)
                _uiState.update { state ->
                    state.copy(
                        deletingId = "",
                        files = state.files.filterNot { it.id == file.id },
                        selected = state.selected - file.id
                    )
                }
                toast("已删除 ${file.filename}")
            } catch (e: Exception) {
                _uiState.update { it.copy(deletingId = "") }
                toast(e.message ?: "删除失败")
            }
        }
    }

    /** 批量删除选中文件；逐个调用官方接口，失败的保留在列表里 */
    fun deleteSelected() {
        val ids = _uiState.value.selected.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val key = withContext(Dispatchers.IO) { KeyManager.getCurrentKey(context) }
            if (key.isEmpty()) {
                toast("请先在首页绑定 API Key")
                return@launch
            }
            _uiState.update { it.copy(batchDeleting = true) }
            val deleted = mutableSetOf<String>()
            var failed = 0
            for (id in ids) {
                try {
                    FilesApi.delete(key, id)
                    deleted.add(id)
                } catch (e: Exception) {
                    failed++
                }
            }
            _uiState.update { state ->
                val remaining = state.files.filterNot { it.id in deleted }
                state.copy(
                    files = remaining,
                    selected = state.selected - deleted,
                    batchDeleting = false,
                    selectionMode = if (remaining.isEmpty()) false else state.selectionMode
                )
            }
            if (deleted.isEmpty()) {
                toast("删除失败，请稍后重试")
            } else if (failed == 0) {
                toast("已删除 ${deleted.size} 个文件")
            } else {
                toast("已删除 ${deleted.size} 个，${failed} 个失败")
            }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
