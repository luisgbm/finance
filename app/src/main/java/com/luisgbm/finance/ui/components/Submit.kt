package com.luisgbm.finance.ui.components

import android.util.Log
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class SubmitStatus { IDLE, WORKING, FAILED, DONE }

/** Base for form screens: runs one write at a time and reports how it went. */
abstract class SubmitViewModel : ViewModel() {
    private val _status = MutableStateFlow(SubmitStatus.IDLE)
    val status: StateFlow<SubmitStatus> = _status.asStateFlow()

    protected fun submit(action: suspend () -> Unit) {
        if (_status.value == SubmitStatus.WORKING || _status.value == SubmitStatus.DONE) return
        _status.value = SubmitStatus.WORKING
        viewModelScope.launch {
            _status.value = try {
                action()
                SubmitStatus.DONE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Finance", "Could not save changes", e)
                SubmitStatus.FAILED
            }
        }
    }

    /** Closes the screen without saving, e.g. because what it was editing no longer exists. */
    protected fun close() {
        _status.value = SubmitStatus.DONE
    }

    fun dismissError() {
        _status.value = SubmitStatus.IDLE
    }
}

/** Leaves the screen once its work is done, or explains that it failed. */
@Composable
fun SubmitEffects(status: SubmitStatus, onDone: () -> Unit, onDismissError: () -> Unit) {
    val currentOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(status) {
        if (status == SubmitStatus.DONE) currentOnDone()
    }
    if (status == SubmitStatus.FAILED) {
        MessageDialog("An error occurred while processing your request, please try again.", onDismissError)
    }
}

@Composable
fun MessageDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Error") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

/** Covers the screen while something has to finish first. */
@Composable
fun LoadingDialog(message: String, onCancel: () -> Unit) {
    AlertDialog(
        // Only the button cancels, so that a stray tap doesn't.
        onDismissRequest = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
                Text(message, Modifier.padding(start = 24.dp))
            }
        },
        confirmButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
fun SaveAction(status: SubmitStatus, onSave: () -> Unit) {
    IconButton(onClick = onSave, enabled = status != SubmitStatus.WORKING) {
        Icon(Icons.Filled.Done, contentDescription = "Save")
    }
}

/** A delete button that asks for confirmation, spelling out the [consequence]. */
@Composable
fun DeleteButton(title: String, consequence: String, onDelete: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    Button(
        onClick = { confirming = true },
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Filled.Delete, contentDescription = null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text("Delete")
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(title) },
            text = { Text(consequence) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onDelete()
                    },
                ) { Text("Delete permanently", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
        )
    }
}
