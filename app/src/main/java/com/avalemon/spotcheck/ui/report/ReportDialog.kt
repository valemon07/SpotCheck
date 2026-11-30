package com.avalemon.spotcheck.ui.report

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.avalemon.spotcheck.appContainer
import com.avalemon.spotcheck.data.MAX_BUILDING
import com.avalemon.spotcheck.data.MAX_DETAILS
import com.avalemon.spotcheck.data.ReportRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ReportViewModel(
    private val repo: ReportRepository,
    private val state: SavedStateHandle,
) : ViewModel() {
    // Draft lives in SavedStateHandle so it survives rotation and process death.
    val building: StateFlow<String> = state.getStateFlow("building", "")
    val details: StateFlow<String> = state.getStateFlow("details", "")

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _sent = MutableStateFlow(false)
    val sent: StateFlow<Boolean> = _sent

    fun setBuilding(v: String) { state["building"] = v.take(MAX_BUILDING) }
    fun setDetails(v: String) { state["details"] = v.take(MAX_DETAILS) }

    fun send() {
        if (_sending.value) return
        _sending.value = true
        _error.value = null
        viewModelScope.launch {
            try {
                repo.send(building.value, details.value)
                // This VM is scoped to the hosting screen, so clear the draft for the next report.
                state["building"] = ""
                state["details"] = ""
                _sent.value = true
            } catch (e: Exception) {
                _error.value = "Couldn't send your suggestion. Please try again."
            } finally {
                _sending.value = false
            }
        }
    }

    fun sentHandled() { _sent.value = false }

    companion object {
        val Factory = viewModelFactory {
            initializer { ReportViewModel(appContainer().reportRepository, createSavedStateHandle()) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReportMissingDialog(
    onDismiss: () -> Unit,
    onSent: () -> Unit,
    vm: ReportViewModel = viewModel(factory = ReportViewModel.Factory),
) {
    val building by vm.building.collectAsStateWithLifecycle()
    val details by vm.details.collectAsStateWithLifecycle()
    val sending by vm.sending.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val sent by vm.sent.collectAsStateWithLifecycle()

    LaunchedEffect(sent) {
        if (sent) {
            vm.sentHandled()
            onSent()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Suggest a missing spot") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Tell us what's missing and we'll add it to the catalog.")
                OutlinedTextField(
                    value = building,
                    onValueChange = vm::setBuilding,
                    label = { Text("Building") },
                    singleLine = true,
                    enabled = !sending,
                )
                OutlinedTextField(
                    value = details,
                    onValueChange = vm::setDetails,
                    label = { Text("What's missing?") },
                    placeholder = { Text("e.g. Floor 3 study room by the stairs") },
                    supportingText = { Text("${details.length}/$MAX_DETAILS") },
                    minLines = 3,
                    enabled = !sending,
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            TextButton(onClick = vm::send, enabled = building.isNotBlank() && details.isNotBlank() && !sending) {
                if (sending) LoadingIndicator(Modifier.size(24.dp)) else Text("Send")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
