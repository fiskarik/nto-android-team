package ru.nto.guestmanagement.mobile.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel

@Composable
fun LoginScreen(container: AppContainer, sessionExpired: Boolean, onLoggedIn: () -> Unit) {
    val model: LoginViewModel = containerViewModel { LoginViewModel(container) }
    LaunchedEffect(model.loggedIn) { if (model.loggedIn) onLoggedIn() }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.login_title), style = MaterialTheme.typography.headlineMedium)
        if (sessionExpired) {
            Text(
                stringResource(R.string.login_session_expired),
                modifier = Modifier.testTag(TestIds.AUTH_SESSION_EXPIRED),
                color = MaterialTheme.colorScheme.error,
            )
        }
        OutlinedTextField(
            value = model.code,
            onValueChange = model::edit,
            label = { Text(stringResource(R.string.login_code_label)) },
            modifier = Modifier.fillMaxWidth().testTag(TestIds.AUTH_CODE),
            enabled = !model.submitting,
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        )
        model.error?.let { message ->
            Text(stringResource(message), Modifier.testTag(TestIds.AUTH_ERROR), color = MaterialTheme.colorScheme.error)
        }
        if (model.submitting) {
            LinearProgressIndicator(Modifier.fillMaxWidth().testTag(TestIds.AUTH_LOADING))
        }
        Button(onClick = model::submit, enabled = model.canSubmit, modifier = Modifier.fillMaxWidth().testTag(TestIds.AUTH_SUBMIT)) {
            Text(stringResource(R.string.login_submit))
        }
    }
}

private class LoginViewModel(private val container: AppContainer) : ViewModel() {
    private val api = RequestsApi(container.httpClient)
    private var checkingSavedSession by mutableStateOf(true)
    var code by mutableStateOf("")
        private set
    var submitting by mutableStateOf(false)
        private set
    var loggedIn by mutableStateOf(false)
        private set
    var error by mutableStateOf<Int?>(null)
        private set

    val canSubmit get() = !checkingSavedSession && !loggedIn && !submitting && codeFormat.matches(code)

    init {
        viewModelScope.launch {
            loggedIn = container.session.current() != null
            checkingSavedSession = false
        }
    }

    fun edit(input: String) {
        code = input
        error = null
    }

    fun submit() {
        if (!canSubmit) return
        val submittedCode = code
        error = null
        submitting = true
        viewModelScope.launch {
            try {
                when (api.auth(submittedCode)) {
                    is ApiResult.Success -> {
                        container.session.save(submittedCode)
                        loggedIn = true
                    }
                    ApiResult.Unauthorized -> error = R.string.login_error_unknown_code
                    ApiResult.Network, is ApiResult.Failure -> error = R.string.login_error_network
                    else -> error = R.string.login_error_other
                }
            } finally {
                submitting = false
            }
        }
    }
}

private val codeFormat = Regex("[A-Za-z0-9]{4}")
