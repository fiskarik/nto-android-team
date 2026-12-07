package ru.nto.guestmanagement.mobile.ui.list

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestStatus
import ru.nto.guestmanagement.mobile.data.RequestSummary
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.formatDate
import ru.nto.guestmanagement.mobile.data.formatInterval
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.StatusLabel
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import ru.nto.guestmanagement.mobile.ui.refresh.RefreshGate
import ru.nto.guestmanagement.mobile.ui.refresh.ResumeEffect

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RequestListScreen(
    container: AppContainer,
    onOpenDetails: (Long) -> Unit,
    onAddRequest: () -> Unit,
    onLogout: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val model: RequestListViewModel = containerViewModel { RequestListViewModel(container) }
    ResumeEffect(model::refresh)
    LaunchedEffect(model.sessionEnd) {
        when (model.sessionEnd) {
            SessionEnd.LOGOUT -> onLogout()
            SessionEnd.EXPIRED -> onSessionExpired()
            null -> Unit
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.list_title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = model::logout, modifier = Modifier.testTag(TestIds.REQUESTS_LOGOUT)) {
                Text(stringResource(R.string.action_logout))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAddRequest, modifier = Modifier.weight(1f).testTag(TestIds.REQUESTS_ADD)) {
                Text(stringResource(R.string.action_add))
            }
            OutlinedButton(onClick = model::refresh, modifier = Modifier.testTag(TestIds.REQUESTS_REFRESH)) {
                Text(stringResource(R.string.action_refresh))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            filters.forEach { filter ->
                FilterChip(
                    selected = model.filter == filter.status,
                    onClick = { model.selectFilter(filter.status) },
                    label = { Text(stringResource(filter.label)) },
                    modifier = Modifier.testTag(filter.tag),
                )
            }
        }
        if (model.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (model.loadFailed) {
            if (model.items == null) {
                Text(
                    stringResource(R.string.list_error), Modifier.testTag(TestIds.REQUESTS_ERROR),
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                Text(stringResource(R.string.offline), Modifier.testTag(TestIds.REQUESTS_OFFLINE))
            }
        }
        val items = model.items
        if (items != null) {
            if (items.isEmpty()) {
                Text(stringResource(R.string.list_empty), Modifier.testTag(TestIds.REQUESTS_EMPTY).padding(vertical = 8.dp))
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(items, key = { _, request -> request.id }) { index, request ->
                        RequestCard(request, index) { onOpenDetails(request.id) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RequestCard(request: RequestSummary, index: Int, onOpen: () -> Unit) {
    val latestOpen by rememberUpdatedState(onOpen)
    Card(
        modifier = Modifier.fillMaxWidth().testTag(TestIds.requestsPos(index))
            .pointerInput(request.id) { detectTapGestures { latestOpen() } }
            .semantics {
                role = Role.Button
                onClick(label = "Открыть заявку") {
                    latestOpen()
                    true
                }
            },
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(request.fullName, Modifier.testTag(TestIds.REQUEST_NAME), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(formatDate(request.validFrom), Modifier.testTag(TestIds.REQUEST_DATE), style = MaterialTheme.typography.bodySmall)
                Text(
                    formatInterval(request.validFrom, request.validTo), Modifier.testTag(TestIds.REQUEST_TIME),
                    style = MaterialTheme.typography.bodySmall,
                )
                StatusLabel(request.status, TestIds.REQUEST_STATUS)
            }
        }
    }
}

private class RequestListViewModel(private val container: AppContainer) : ViewModel() {
    private val api = RequestsApi(container.httpClient)
    private val refreshGate = RefreshGate()
    private var generation = 0
    private var endingSession = false

    var filter by mutableStateOf<RequestStatus?>(null)
        private set
    var items by mutableStateOf<List<RequestSummary>?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadFailed by mutableStateOf(false)
        private set
    var sessionEnd by mutableStateOf<SessionEnd?>(null)
        private set

    fun selectFilter(status: RequestStatus?) {
        if (filter == status || endingSession) return
        generation++
        refreshGate.cancel()
        filter = status
        items = null
        loadFailed = false
        refresh()
    }

    fun refresh() {
        if (endingSession) return
        val currentGeneration = generation
        val selected = filter
        refreshGate.launch(viewModelScope) {
            loading = true
            try {
                val code = container.session.current()
                val response = if (code == null) ApiResult.Unauthorized else api.list(code, selected)
                if (currentGeneration != generation || endingSession) return@launch
                when (response) {
                    is ApiResult.Success -> {
                        items = response.value
                        loadFailed = false
                    }
                    ApiResult.Unauthorized -> {
                        endingSession = true
                        container.session.clear()
                        sessionEnd = SessionEnd.EXPIRED
                    }
                    else -> loadFailed = true
                }
            } finally {
                if (currentGeneration == generation) loading = false
            }
        }
    }

    fun logout() {
        if (endingSession) return
        endingSession = true
        refreshGate.cancel()
        viewModelScope.launch {
            container.session.clear()
            sessionEnd = SessionEnd.LOGOUT
        }
    }
}

private enum class SessionEnd { LOGOUT, EXPIRED }

private data class StatusFilter(val status: RequestStatus?, val label: Int, val tag: String)

private val filters = listOf(
    StatusFilter(null, R.string.filter_all, TestIds.REQUESTS_FILTER_ALL),
    StatusFilter(RequestStatus.PENDING, R.string.filter_pending, TestIds.REQUESTS_FILTER_PENDING),
    StatusFilter(RequestStatus.APPROVED, R.string.filter_approved, TestIds.REQUESTS_FILTER_APPROVED),
    StatusFilter(RequestStatus.REJECTED, R.string.filter_rejected, TestIds.REQUESTS_FILTER_REJECTED),
    StatusFilter(RequestStatus.CANCELLED, R.string.filter_cancelled, TestIds.REQUESTS_FILTER_CANCELLED),
)
