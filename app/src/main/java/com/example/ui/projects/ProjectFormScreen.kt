package com.example.ui.projects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.util.Formatters
import com.example.ui.components.DatePickerOutlinedField
import com.example.ui.components.DropdownSelectorField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectFormScreen(
    projectId: Long?,
    defaultCurrencyCode: String,
    viewModel: ProjectsViewModel,
    onNavigateBack: () -> Unit,
    onProjectSaved: (Long) -> Unit
) {
    val unifiedCurrencyCode = defaultCurrencyCode.trim().uppercase().ifBlank { "USD" }
    var form by remember { mutableStateOf(ProjectFormState(currencyCode = unifiedCurrencyCode)) }
    var loaded by remember(projectId) { mutableStateOf(false) }

    LaunchedEffect(projectId, unifiedCurrencyCode) {
        val loadedForm = viewModel.loadProjectForForm(projectId)
        form = loadedForm.copy(currencyCode = unifiedCurrencyCode)
        loaded = true
    }

    val isEditing = projectId != null && projectId > 0L

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isEditing) stringResource(R.string.project_form_edit) else stringResource(R.string.project_form_new),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Project Information",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = form.name,
                    onValueChange = { form = form.copy(name = it, nameError = null) },
                    label = { Text(stringResource(R.string.project_form_name)) },
                    placeholder = { Text("e.g., Oakwood 2-Story Residence") },
                    isError = form.nameError != null,
                    supportingText = form.nameError?.let { err -> { Text(err) } },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("project_name_input")
                )

                DropdownSelectorField(
                    label = stringResource(R.string.project_form_type),
                    selectedLabel = form.projectType,
                    options = Formatters.projectTypes,
                    optionLabel = { it },
                    onOptionSelected = { form = form.copy(projectType = it) },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = form.address,
                    onValueChange = { form = form.copy(address = it) },
                    label = { Text(stringResource(R.string.project_address)) },
                    placeholder = { Text("Street, Plot No., City") },
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("project_address_input")
                )

                Text(
                    text = stringResource(R.string.project_site_owner_details),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = form.clientName,
                    onValueChange = { form = form.copy(clientName = it) },
                    label = { Text(stringResource(R.string.project_form_client)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("project_client_input")
                )

                OutlinedTextField(
                    value = form.contactNumber,
                    onValueChange = { form = form.copy(contactNumber = it) },
                    label = { Text(stringResource(R.string.project_contact)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("project_contact_input")
                )

                Text(
                    text = stringResource(R.string.project_schedule),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DatePickerOutlinedField(
                        label = stringResource(R.string.project_form_start_date),
                        dateMillis = form.startDateMillis,
                        onDateSelected = { form = form.copy(startDateMillis = it, dateError = null) },
                        modifier = Modifier.weight(1f)
                    )
                    DatePickerOutlinedField(
                        label = stringResource(R.string.project_form_end_date),
                        dateMillis = form.expectedCompletionDateMillis,
                        onDateSelected = { form = form.copy(expectedCompletionDateMillis = it, dateError = null) },
                        errorText = form.dateError,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = form.estimatedBudgetText,
                    onValueChange = { input ->
                        if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            form = form.copy(estimatedBudgetText = input, budgetError = null)
                        }
                    },
                    label = { Text(stringResource(R.string.project_form_budget)) },
                    prefix = { Text(Formatters.symbolFor(unifiedCurrencyCode)) },
                    trailingIcon = {
                        Text(
                            text = unifiedCurrencyCode,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .testTag("project_budget_currency_badge")
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = form.budgetError != null,
                    supportingText = {
                        Text(
                            text = form.budgetError ?: stringResource(
                                R.string.project_form_using_app_currency,
                                unifiedCurrencyCode
                            )
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("project_budget_input")
                )

                OutlinedTextField(
                    value = form.description,
                    onValueChange = { form = form.copy(description = it) },
                    label = { Text(stringResource(R.string.project_form_description)) },
                    placeholder = { Text("Floors, built-up area, key milestones or contractor notes...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))

                Button(
                    onClick = {
                        viewModel.saveProject(
                            form = form.copy(currencyCode = unifiedCurrencyCode),
                            onSaved = onProjectSaved,
                            onValidationError = { updated -> form = updated }
                        )
                    },
                    enabled = loaded && !form.isSaving,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("save_project_button")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isEditing) stringResource(R.string.project_form_update) else stringResource(R.string.project_form_save),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
