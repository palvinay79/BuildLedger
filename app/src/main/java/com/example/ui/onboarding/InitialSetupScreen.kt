package com.example.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.calculator.MeasurementUnit
import com.example.domain.i18n.AppLocaleManager
import com.example.domain.i18n.SupportedLanguages
import com.example.domain.util.CurrencyOption
import com.example.domain.util.Formatters
import com.example.ui.settings.LanguageOptionCard
import com.example.ui.settings.matchesQuery
import com.example.ui.theme.BlueprintHeroAccent

/**
 * Default values applied if the user skips or leaves any preference unselected
 * during first-time registration/start setup.
 */
object InitialSetupDefaults {
    const val DEFAULT_LANGUAGE_TAG = "en"
    const val DEFAULT_CURRENCY_CODE = "USD"
    val DEFAULT_MEASUREMENT_UNIT = MeasurementUnit.INCHES

    data class ResolvedPreferences(
        val languageTag: String,
        val currencyCode: String,
        val measurementUnit: MeasurementUnit
    )

    fun resolve(
        selectedLanguageTag: String?,
        selectedCurrencyCode: String?,
        selectedMeasurementUnit: MeasurementUnit?
    ): ResolvedPreferences {
        return ResolvedPreferences(
            languageTag = selectedLanguageTag ?: DEFAULT_LANGUAGE_TAG,
            currencyCode = selectedCurrencyCode
                ?.trim()
                ?.uppercase()
                ?.takeIf { it.isNotEmpty() }
                ?: DEFAULT_CURRENCY_CODE,
            measurementUnit = selectedMeasurementUnit ?: DEFAULT_MEASUREMENT_UNIT
        )
    }
}

@Composable
fun InitialSetupScreen(
    availableCurrencies: List<CurrencyOption>,
    onComplete: (InitialSetupDefaults.ResolvedPreferences) -> Unit
) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) } // 0 = Language, 1 = Currency, 2 = Measurement

    // Nullable selections so we know whether the user actively chose an option
    var selectedLanguageTag by remember { mutableStateOf<String?>(null) }
    var selectedCurrencyCode by remember { mutableStateOf<String?>(null) }
    var selectedMeasurementUnit by remember { mutableStateOf<MeasurementUnit?>(null) }

    var languageQuery by remember { mutableStateOf("") }
    var currencyQuery by remember { mutableStateOf("") }

    val detectedSystemLanguage = remember {
        SupportedLanguages.matchLocale(AppLocaleManager.getSystemDefaultLocale())
    }

    val effectiveLanguageTag = selectedLanguageTag ?: InitialSetupDefaults.DEFAULT_LANGUAGE_TAG
    val effectiveCurrencyCode = selectedCurrencyCode ?: InitialSetupDefaults.DEFAULT_CURRENCY_CODE
    val effectiveMeasurementUnit = selectedMeasurementUnit ?: InitialSetupDefaults.DEFAULT_MEASUREMENT_UNIT

    BackHandler(enabled = step > 0) {
        step -= 1
    }

    fun finishSetup() {
        val resolved = InitialSetupDefaults.resolve(
            selectedLanguageTag = selectedLanguageTag,
            selectedCurrencyCode = selectedCurrencyCode,
            selectedMeasurementUnit = selectedMeasurementUnit
        )
        AppLocaleManager.setLanguage(context, resolved.languageTag)
        onComplete(resolved)
    }

    val defaultBadge = stringResource(R.string.setup_default_badge)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.setup_welcome_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.setup_step_indicator, step + 1, 3),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(
                        onClick = { finishSetup() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("setup_skip_button")
                    ) {
                        Text(
                            text = stringResource(R.string.setup_skip),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // 3-step progress bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    repeat(3) { index ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (index <= step) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                        )
                    }
                }

                // Defaults notice
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.setup_skip_defaults_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = { step -= 1 },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("setup_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_back),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (step < 2) {
                                step += 1
                            } else {
                                finishSetup()
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag(if (step < 2) "setup_next_button" else "setup_finish_button")
                    ) {
                        Text(
                            text = if (step < 2) {
                                stringResource(R.string.setup_next)
                            } else {
                                stringResource(R.string.setup_get_started)
                            },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = if (step < 2) Icons.AutoMirrored.Filled.ArrowForward else Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            when (step) {
                0 -> {
                    val q = languageQuery.trim().lowercase()
                    val filteredIndian = remember(q) {
                        if (q.isEmpty()) SupportedLanguages.indian
                        else SupportedLanguages.indian.filter { it.matchesQuery(q) }
                    }
                    val filteredIntl = remember(q) {
                        if (q.isEmpty()) SupportedLanguages.international
                        else SupportedLanguages.international.filter { it.matchesQuery(q) }
                    }
                    val showSystem = remember(q, detectedSystemLanguage) {
                        q.isEmpty() ||
                            "system default".contains(q) ||
                            detectedSystemLanguage.nativeName.lowercase().contains(q) ||
                            detectedSystemLanguage.englishName.lowercase().contains(q)
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "lang_step_header") {
                            SetupStepHeader(
                                icon = Icons.Filled.Language,
                                title = stringResource(R.string.settings_language),
                                subtitle = stringResource(R.string.settings_language_subtitle)
                            )
                        }
                        item(key = "lang_search") {
                            OutlinedTextField(
                                value = languageQuery,
                                onValueChange = { languageQuery = it },
                                placeholder = { Text(stringResource(R.string.settings_language_search_hint)) },
                                leadingIcon = {
                                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                trailingIcon = {
                                    if (languageQuery.isNotEmpty()) {
                                        IconButton(onClick = { languageQuery = "" }) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = stringResource(R.string.action_clear_search),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("setup_language_search")
                            )
                        }
                        if (showSystem) {
                            item(key = "setup_system") {
                                LanguageOptionCard(
                                    flag = "🌐",
                                    nativeName = stringResource(R.string.settings_language_system_default),
                                    subtitle = stringResource(
                                        R.string.settings_language_system_desc,
                                        detectedSystemLanguage.nativeName
                                    ),
                                    isSelected = selectedLanguageTag == SupportedLanguages.SYSTEM_DEFAULT_TAG,
                                    isRtl = detectedSystemLanguage.isRtl,
                                    badgeText = null,
                                    testTag = "setup_lang_system",
                                    onClick = {
                                        selectedLanguageTag = SupportedLanguages.SYSTEM_DEFAULT_TAG
                                        AppLocaleManager.setLanguage(context, SupportedLanguages.SYSTEM_DEFAULT_TAG)
                                    }
                                )
                            }
                        }
                        if (filteredIndian.isNotEmpty()) {
                            item(key = "setup_indian_hdr") {
                                Text(
                                    text = stringResource(R.string.settings_language_indian_group),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                                )
                            }
                            items(filteredIndian, key = { "setup_in_${it.tag}" }) { lang ->
                                LanguageOptionCard(
                                    flag = lang.flag,
                                    nativeName = lang.nativeName,
                                    subtitle = lang.englishName,
                                    isSelected = effectiveLanguageTag.equals(lang.tag, ignoreCase = true),
                                    isRtl = lang.isRtl,
                                    badgeText = if (lang.tag == InitialSetupDefaults.DEFAULT_LANGUAGE_TAG) defaultBadge else null,
                                    testTag = "setup_lang_${lang.tag}",
                                    onClick = {
                                        selectedLanguageTag = lang.tag
                                        AppLocaleManager.setLanguage(context, lang.tag)
                                    }
                                )
                            }
                        }
                        if (filteredIntl.isNotEmpty()) {
                            item(key = "setup_intl_hdr") {
                                Text(
                                    text = stringResource(R.string.settings_language_international_group),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                                )
                            }
                            items(filteredIntl, key = { "setup_intl_${it.tag}" }) { lang ->
                                LanguageOptionCard(
                                    flag = lang.flag,
                                    nativeName = lang.nativeName,
                                    subtitle = lang.englishName,
                                    isSelected = effectiveLanguageTag.equals(lang.tag, ignoreCase = true),
                                    isRtl = lang.isRtl,
                                    badgeText = null,
                                    testTag = "setup_lang_${lang.tag}",
                                    onClick = {
                                        selectedLanguageTag = lang.tag
                                        AppLocaleManager.setLanguage(context, lang.tag)
                                    }
                                )
                            }
                        }
                        item(key = "lang_bottom_pad") { Spacer(modifier = Modifier.height(12.dp)) }
                    }
                }

                1 -> {
                    val q = currencyQuery.trim().lowercase()
                    val filteredCurrencies = remember(q, availableCurrencies) {
                        if (q.isEmpty()) availableCurrencies
                        else availableCurrencies.filter {
                            it.code.lowercase().contains(q) ||
                                it.label.lowercase().contains(q) ||
                                it.symbol.lowercase().contains(q)
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "curr_step_header") {
                            SetupStepHeader(
                                icon = Icons.Filled.CurrencyExchange,
                                title = stringResource(R.string.settings_currency),
                                subtitle = stringResource(R.string.settings_app_currency_subtitle)
                            )
                        }
                        item(key = "curr_search") {
                            OutlinedTextField(
                                value = currencyQuery,
                                onValueChange = { currencyQuery = it },
                                placeholder = { Text(stringResource(R.string.settings_search_currency)) },
                                leadingIcon = {
                                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                trailingIcon = {
                                    if (currencyQuery.isNotEmpty()) {
                                        IconButton(onClick = { currencyQuery = "" }) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = stringResource(R.string.action_clear_search),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("setup_currency_search")
                            )
                        }
                        items(filteredCurrencies, key = { it.code }) { option ->
                            val isSelected = option.code.equals(effectiveCurrencyCode, ignoreCase = true)
                            val isDefault = option.code.equals(InitialSetupDefaults.DEFAULT_CURRENCY_CODE, ignoreCase = true)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { selectedCurrencyCode = option.code }
                                    .testTag("setup_currency_${option.code}"),
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    if (isSelected) 1.5.dp else 1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.surfaceContainerLowest
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = option.symbol.trim(),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = option.code,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                                            ) {
                                                Text(
                                                    text = Formatters.formatStyleBadge(option.code),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                            if (isDefault) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = BlueprintHeroAccent.copy(alpha = 0.18f)
                                                ) {
                                                    Text(
                                                        text = defaultBadge,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                        color = BlueprintHeroAccent,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "curr_bottom_pad") { Spacer(modifier = Modifier.height(12.dp)) }
                    }
                }

                else -> {
                    val orderedUnits = remember {
                        listOf(
                            MeasurementUnit.INCHES,
                            MeasurementUnit.FEET,
                            MeasurementUnit.METERS,
                            MeasurementUnit.CENTIMETERS
                        )
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "meas_step_header") {
                            SetupStepHeader(
                                icon = Icons.Filled.Straighten,
                                title = stringResource(R.string.settings_default_measurement_unit),
                                subtitle = stringResource(R.string.settings_measurement_unit_desc)
                            )
                        }
                        items(orderedUnits, key = { it.name }) { unit ->
                            val isSelected = unit == effectiveMeasurementUnit
                            val isDefault = unit == InitialSetupDefaults.DEFAULT_MEASUREMENT_UNIT
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 60.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { selectedMeasurementUnit = unit }
                                    .testTag("setup_measurement_${unit.name.lowercase()}"),
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    if (isSelected) 1.5.dp else 1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.surfaceContainerLowest
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = unit.shortLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = unit.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (isDefault) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = BlueprintHeroAccent.copy(alpha = 0.18f)
                                                ) {
                                                    Text(
                                                        text = defaultBadge,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                        color = BlueprintHeroAccent,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "${unit.description} (${unit.areaLabel}, ${unit.volumeLabel})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupStepHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
