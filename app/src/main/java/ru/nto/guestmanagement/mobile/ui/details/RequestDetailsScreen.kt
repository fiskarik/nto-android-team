package ru.nto.guestmanagement.mobile.ui.details

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestDetails
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.formatDateTime
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.StatusLabel
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate
import ru.nto.guestmanagement.mobile.ui.refresh.ResumeEffect

@Composable
fun RequestDetailsScreen(
    container: AppContainer,
    requestId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val model: RequestDetailsViewModel = containerViewModel { RequestDetailsViewModel(container, requestId) }
    var showConfirmation by rememberSaveable(requestId) { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    ResumeEffect(model::refresh)
    LaunchedEffect(model.sessionExpired) { if (model.sessionExpired) onSessionExpired() }

    val details = model.details
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, modifier = Modifier.testTag(TestIds.DETAILS_BACK)) {
                Text(stringResource(R.string.action_back))
            }
            Text(stringResource(R.string.details_title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = model::refresh, modifier = Modifier.testTag(TestIds.DETAILS_REFRESH)) {
                Text(stringResource(R.string.action_refresh))
            }
        }
        if (model.loading || model.cancelling) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (model.loadFailed && details != null) {
            Text(stringResource(R.string.offline), Modifier.testTag(TestIds.DETAILS_OFFLINE))
        }
        model.cancelError?.let { message ->
            Text(
                stringResource(message), Modifier.testTag(TestIds.DETAILS_CANCEL_ERROR),
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (details != null) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DetailsContent(details)
            }
        } else if (model.loadFailed) {
            Text(
                stringResource(R.string.details_error), Modifier.testTag(TestIds.DETAILS_ERROR),
                color = MaterialTheme.colorScheme.error,
            )
            OutlinedButton(onClick = model::refresh, modifier = Modifier.testTag(TestIds.DETAILS_RETRY)) {
                Text(stringResource(R.string.action_retry))
            }
        }

        if (details?.status == RequestStatus.PENDING) {
            Button(
                onClick = { showConfirmation = true },
                enabled = !model.cancelling,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag(TestIds.DETAILS_CANCEL),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) {
                Text(stringResource(R.string.details_cancel))
            }
        }
    }

    if (showConfirmation && details?.status == RequestStatus.PENDING) {
        AlertDialog(
            onDismissRequest = { showConfirmation = false },
            title = { Text(stringResource(R.string.details_cancel_title)) },
            text = { Text(stringResource(R.string.details_cancel_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmation = false
                        model.cancelRequest()
                    },
                    modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_CONFIRM),
                ) {
                    Text(stringResource(R.string.details_cancel))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmation = false },
                    modifier = Modifier.testTag(TestIds.DETAILS_CANCEL_DISMISS),
                ) {
                    Text(stringResource(R.string.action_back))
                }
            },
        )
    }
}

@Composable
private fun DetailsContent(details: RequestDetails) {
    DetailField(R.string.details_label_id, details.id.toString(), TestIds.DETAILS_ID)
    DetailField(R.string.details_label_name, details.fullName, TestIds.DETAILS_NAME)
    DetailField(R.string.details_label_phone, details.phone, TestIds.DETAILS_PHONE)
    if (!details.organization.isNullOrBlank()) {
        DetailField(R.string.details_label_organization, details.organization, TestIds.DETAILS_ORGANIZATION)
    }
    DetailField(R.string.details_label_purpose, details.purpose, TestIds.DETAILS_PURPOSE)
    DetailField(R.string.details_label_from, formatDateTime(details.validFrom), TestIds.DETAILS_VALID_FROM)
    DetailField(R.string.details_label_to, formatDateTime(details.validTo), TestIds.DETAILS_VALID_TO)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        DetailLabel(R.string.details_label_status)
        StatusLabel(details.status, TestIds.DETAILS_STATUS)
    }
    DetailField(R.string.details_label_created, formatDateTime(details.createdAt), TestIds.DETAILS_CREATED_AT)
    DetailField(R.string.details_label_updated, formatDateTime(details.updatedAt), TestIds.DETAILS_UPDATED_AT)
    if (details.status == RequestStatus.REJECTED && details.comment != null) {
        DetailField(R.string.details_label_comment, details.comment, TestIds.DETAILS_COMMENT)
    }
}

@Composable
private fun DetailField(label: Int, value: String, tag: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        DetailLabel(label)
        Text(value, Modifier.testTag(tag), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun DetailLabel(label: Int) {
    Text(
        stringResource(label),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
    )
}

private class RequestDetailsViewModel(private val container: AppContainer, private val requestId: Long) : ViewModel() {
    private val api = RequestsApi(container.httpClient)
    private val refreshGate = RefreshGate()
    private var generation = 0
    private var endingSession = false

    var details by mutableStateOf<RequestDetails?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var cancelling by mutableStateOf(false)
        private set
    var loadFailed by mutableStateOf(false)
        private set
    var cancelError by mutableStateOf<Int?>(null)
        private set
    var sessionExpired by mutableStateOf(false)
        private set

    fun refresh() {
        if (cancelling || endingSession) return
        val currentGeneration = generation
        refreshGate.launch(viewModelScope) {
            loading = true
            try {
                val code = container.session.current()
                val response = if (code == null) ApiResult.Unauthorized else api.get(code, requestId)
                if (currentGeneration != generation) return@launch
                when (response) {
                    is ApiResult.Success -> {
                        details = response.value
                        loadFailed = false
                    }
                    ApiResult.Unauthorized -> expireSession()
                    else -> loadFailed = true
                }
            } finally {
                if (currentGeneration == generation) loading = false
            }
        }
    }

    fun cancelRequest() {
        if (details?.status != RequestStatus.PENDING || cancelling || endingSession) return
        generation++
        refreshGate.cancel()
        loading = false
        cancelling = true
        viewModelScope.launch {
            var reload = false
            try {
                val code = container.session.current()
                val response = if (code == null) ApiResult.Unauthorized else api.cancel(code, requestId)
                when (response) {
                    is ApiResult.Success -> {
                        details = response.value
                        loadFailed = false
                        cancelError = null
                    }
                    ApiResult.Unauthorized -> expireSession()
                    is ApiResult.Conflict -> {
                        cancelError = R.string.details_cancel_conflict
                        reload = true
                    }
                    ApiResult.Network, is ApiResult.Failure -> cancelError = R.string.details_cancel_network
                    else -> cancelError = R.string.details_cancel_other
                }
            } finally {
                cancelling = false
            }
            if (reload) refresh()
        }
    }

    private suspend fun expireSession() {
        endingSession = true
        container.session.clear()
        sessionExpired = true
    }
}
