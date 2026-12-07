package ru.nto.guestmanagement.mobile.ui.form

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.nto.guestmanagement.mobile.R
import ru.nto.guestmanagement.mobile.data.ApiResult
import ru.nto.guestmanagement.mobile.data.CreateRequestBody
import ru.nto.guestmanagement.mobile.data.RequestsApi
import ru.nto.guestmanagement.mobile.data.toApi
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.ui.TestIds
import ru.nto.guestmanagement.mobile.ui.common.containerViewModel
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

@Composable
fun RequestFormScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onCreated: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val model: RequestFormViewModel = containerViewModel { RequestFormViewModel(container) }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(model.outcome) {
        when (model.outcome) {
            FormOutcome.CREATED -> onCreated()
            FormOutcome.SESSION_EXPIRED -> onSessionExpired()
            null -> Unit
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onBack, modifier = Modifier.testTag(TestIds.FORM_BACK)) {
                Text(stringResource(R.string.action_back))
            }
            Text(stringResource(R.string.form_title), style = MaterialTheme.typography.headlineSmall)
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FormField.entries.forEach { field ->
                val clientError = model.clientErrors[field]
                val error = field.apiName?.let { model.serverErrors[it] }
                    ?: clientError?.let { stringResource(it) }
                FormInput(field, model.values[field].orEmpty(), error, !model.sending) { model.edit(field, it) }
            }
        }
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            model.commonError?.let { message ->
                Text(
                    stringResource(message), Modifier.testTag(TestIds.FORM_ERROR_COMMON),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (model.sending) {
                LinearProgressIndicator(Modifier.fillMaxWidth().testTag(TestIds.FORM_LOADING))
            }
            Button(
                onClick = {
                    keyboard?.hide()
                    model.submit()
                },
                enabled = !model.sending && model.outcome == null,
                modifier = Modifier.fillMaxWidth().testTag(TestIds.FORM_SUBMIT),
            ) {
                Text(stringResource(R.string.form_submit))
            }
        }
    }
}

@Composable
private fun FormInput(field: FormField, value: String, error: String?, enabled: Boolean, onEdit: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onEdit,
            modifier = Modifier.fillMaxWidth().testTag(field.tag),
            label = { Text(stringResource(field.label)) },
            enabled = enabled,
            singleLine = field != FormField.PURPOSE,
            maxLines = if (field == FormField.PURPOSE) 3 else 1,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (field == FormField.PHONE) KeyboardType.Phone else KeyboardType.Text,
            ),
            isError = error != null,
        )
        if (error != null) {
            Text(
                error, Modifier.testTag(field.errorTag).padding(start = 4.dp, top = 2.dp),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private class RequestFormViewModel(private val container: AppContainer) : ViewModel() {
    private val api = RequestsApi(container.httpClient)
    private var attempted = false

    var values by mutableStateOf<Map<FormField, String>>(emptyMap())
        private set
    var clientErrors by mutableStateOf<Map<FormField, Int>>(emptyMap())
        private set
    var serverErrors by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var commonError by mutableStateOf<Int?>(null)
        private set
    var sending by mutableStateOf(false)
        private set
    var outcome by mutableStateOf<FormOutcome?>(null)
        private set

    fun edit(field: FormField, value: String) {
        values = values + (field to value)
        field.apiName?.let { serverErrors = serverErrors - it }
        if (attempted) validate()
    }

    fun submit() {
        if (sending || outcome != null) return
        attempted = true
        commonError = null
        val body = validate() ?: return
        sending = true
        viewModelScope.launch {
            try {
                val code = container.session.current()
                val response = if (code == null) ApiResult.Unauthorized else api.create(code, body)
                when (response) {
                    is ApiResult.Success -> outcome = FormOutcome.CREATED
                    ApiResult.Unauthorized -> {
                        container.session.clear()
                        outcome = FormOutcome.SESSION_EXPIRED
                    }
                    is ApiResult.FieldErrors -> serverErrors = response.errors
                    is ApiResult.Conflict -> commonError = R.string.form_error_duplicate
                    ApiResult.Network, is ApiResult.Failure -> commonError = R.string.form_error_network
                    else -> commonError = R.string.form_error_other
                }
            } finally {
                sending = false
            }
        }
    }

    private fun validate(): CreateRequestBody? {
        val fullName = value(FormField.NAME)
        val phone = value(FormField.PHONE)
        val organization = value(FormField.ORGANIZATION)
        val purpose = value(FormField.PURPOSE)
        val date = parseDate(value(FormField.DATE))
        val timeFrom = parseTime(value(FormField.FROM))
        val timeTo = parseTime(value(FormField.TO))
        val from = if (date != null && timeFrom != null) date.atTime(timeFrom) else null
        val to = if (date != null && timeTo != null) date.atTime(timeTo) else null
        val now = container.timeProvider.now()

        val errors = mutableMapOf<FormField, Int>()
        if (fullName.characterCount() !in 5..150) errors[FormField.NAME] = R.string.form_error_full_name
        if (!phoneFormat.matches(phone)) errors[FormField.PHONE] = R.string.form_error_phone
        if (organization.characterCount() > 150) errors[FormField.ORGANIZATION] = R.string.form_error_organization
        if (purpose.characterCount() !in 5..200) errors[FormField.PURPOSE] = R.string.form_error_purpose
        if (date == null) errors[FormField.DATE] = R.string.form_error_date
        when {
            timeFrom == null -> errors[FormField.FROM] = R.string.form_error_time_from_format
            from != null && from.isBefore(now) -> errors[FormField.FROM] = R.string.form_error_time_from_past
        }
        when {
            timeTo == null -> errors[FormField.TO] = R.string.form_error_time_to_format
            timeFrom != null && !timeTo.isAfter(timeFrom) -> errors[FormField.TO] = R.string.form_error_time_to_order
        }

        clientErrors = errors
        if (errors.isNotEmpty()) return null
        return CreateRequestBody(
            fullName, phone, organization.ifEmpty { null }, purpose, checkNotNull(from).toApi(), checkNotNull(to).toApi(),
        )
    }

    private fun value(field: FormField): String = values[field].orEmpty().trim()
}

private enum class FormOutcome { CREATED, SESSION_EXPIRED }

private enum class FormField(val label: Int, val tag: String, val errorTag: String, val apiName: String?) {
    NAME(R.string.form_full_name, TestIds.FORM_FULL_NAME, TestIds.FORM_ERROR_FULL_NAME, "fullName"),
    PHONE(R.string.form_phone, TestIds.FORM_PHONE, TestIds.FORM_ERROR_PHONE, "phone"),
    ORGANIZATION(R.string.form_organization, TestIds.FORM_ORGANIZATION, TestIds.FORM_ERROR_ORGANIZATION, "organization"),
    PURPOSE(R.string.form_purpose, TestIds.FORM_PURPOSE, TestIds.FORM_ERROR_PURPOSE, "purpose"),
    DATE(R.string.form_date, TestIds.FORM_DATE, TestIds.FORM_ERROR_DATE, null),
    FROM(R.string.form_time_from, TestIds.FORM_TIME_FROM, TestIds.FORM_ERROR_VALID_FROM, "validFrom"),
    TO(R.string.form_time_to, TestIds.FORM_TIME_TO, TestIds.FORM_ERROR_VALID_TO, "validTo"),
}

private val phoneFormat = Regex("[+]7[0-9]{10}")
private val datePattern = Regex("[0-9]{2}[.][0-9]{2}[.][0-9]{4}")
private val timePattern = Regex("[0-9]{2}:[0-9]{2}")
private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

private fun parseDate(text: String): LocalDate? {
    if (!datePattern.matches(text)) return null
    return try {
        LocalDate.parse(text, dateFormat).takeIf { it.year >= 1 }
    } catch (_: DateTimeParseException) {
        null
    }
}

private fun parseTime(text: String): LocalTime? {
    if (!timePattern.matches(text)) return null
    return try {
        LocalTime.parse(text, timeFormat)
    } catch (_: DateTimeParseException) {
        null
    }
}

private fun String.characterCount(): Int = codePointCount(0, length)
