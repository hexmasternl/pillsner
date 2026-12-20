package nl.hexmaster.pillsner.ui.medicines.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch
import nl.hexmaster.pillsner.R
import nl.hexmaster.pillsner.domain.intake.CorrectionChoice
import nl.hexmaster.pillsner.domain.model.DoseId
import nl.hexmaster.pillsner.domain.model.TimeDeviationHistory
import nl.hexmaster.pillsner.domain.model.UsageHistory
import nl.hexmaster.pillsner.domain.model.UsagePeriod
import nl.hexmaster.pillsner.ui.home.EmptyState
import nl.hexmaster.pillsner.ui.theme.PillsnerTheme
import nl.hexmaster.pillsner.ui.theme.Sizes
import nl.hexmaster.pillsner.ui.theme.Spacing
import nl.hexmaster.pillsner.ui.theme.tileContainerColor

/** Stable tags for the usage history screen's content, for semantics tests. */
object MedicineHistoryTestTags {
    const val TITLE = "medicine_history_title"
    const val BACK = "medicine_history_back"
    const val MEDICINE_NAME = "medicine_history_medicine_name"
    const val LOADING = "medicine_history_loading"
    const val PERIOD_PREFIX = "medicine_history_period_"
    const val ADHERENCE = "medicine_history_adherence"
    const val SCHEDULED = "medicine_history_scheduled"
    const val TAKEN = "medicine_history_taken"
    const val CHART_HEADER = "medicine_history_chart_header"
    const val RECORDS_START = "medicine_history_records_start"
    const val EMPTY = "medicine_history_empty"
    const val TIMING_CHART_HEADER = "medicine_history_timing_chart_header"
    const val TIMING_OVERALL = "medicine_history_timing_overall"
}

/**
 * One medicine's record over a chosen period (app-medicine-usage-history design D6).
 *
 * Below the figures sits the Recent doses list (intake-correction design D6). Tapping an answered
 * dose there is the screen's one way to change a record. The medicine's name sits in the content
 * rather than in the app bar, so a long name wraps instead of being truncated.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicineHistoryScreen(
    uiState: MedicineHistoryUiState,
    onPeriodSelected: (UsagePeriod) -> Unit,
    onDoseSelected: (DoseId) -> Unit,
    onCorrectionChoiceSelected: (CorrectionChoice) -> Unit,
    onCorrectionSaved: () -> Unit,
    onCorrectionDismissed: () -> Unit,
    onMessageShown: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    MessageSnackbar(
        message = uiState.message,
        snackbarHostState = snackbarHostState,
        onMessageShown = onMessageShown,
    )

    uiState.correctionSheet?.let { sheet ->
        CorrectionSheet(
            state = sheet,
            onChoiceSelected = onCorrectionChoiceSelected,
            onSave = onCorrectionSaved,
            onDismiss = onCorrectionDismissed,
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.usage_history_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.testTag(MedicineHistoryTestTags.TITLE),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag(MedicineHistoryTestTags.BACK)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(Modifier.testTag(MedicineHistoryTestTags.LOADING))
            }
            return@Scaffold
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier
                    .widthIn(max = Spacing.contentMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.screenEdge, vertical = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.xl),
            ) {
                Text(
                    text = uiState.medicineName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .semantics { heading() }
                        .testTag(MedicineHistoryTestTags.MEDICINE_NAME),
                )

                PeriodSelector(selected = uiState.period, onPeriodSelected = onPeriodSelected)

                val history = uiState.history
                if (history == null || history.isEmpty) {
                    EmptyState(
                        icon = R.drawable.ic_history,
                        title = stringResource(R.string.usage_history_empty_title),
                        hint = stringResource(R.string.usage_history_empty_hint),
                        modifier = Modifier.testTag(MedicineHistoryTestTags.EMPTY),
                    )
                } else {
                    SummaryCard(history)
                    UsageBreakdown(history)
                    ChartCard(history)
                    uiState.timeDeviation
                        ?.takeIf { it.averageMinutes != null }
                        ?.let { TimeDeviationChartCard(it) }
                }

                RecentDosesSection(rows = uiState.recentDoses, onDoseSelected = onDoseSelected)
            }
        }
    }
}

/**
 * Shows [message] once and reports it shown. The snackbar runs in a scope of its own, so clearing
 * the message in state does not cancel the snackbar that is on screen.
 */
@Composable
private fun MessageSnackbar(
    message: MedicineHistoryMessage?,
    snackbarHostState: SnackbarHostState,
    onMessageShown: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val text = when (message) {
        MedicineHistoryMessage.DoseUpdatedInTheMeantime -> stringResource(R.string.usage_history_correction_changed)
        null -> null
    }
    LaunchedEffect(message) {
        if (text != null) {
            scope.launch { snackbarHostState.showSnackbar(text) }
            onMessageShown()
        }
    }
}

/** The three periods as a single-choice row; the selection is the window everything is read over. */
@Composable
private fun PeriodSelector(
    selected: UsagePeriod,
    onPeriodSelected: (UsagePeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        UsagePeriod.entries.forEachIndexed { index, period ->
            SegmentedButton(
                selected = period == selected,
                onClick = { onPeriodSelected(period) },
                shape = SegmentedButtonDefaults.itemShape(index, UsagePeriod.entries.size),
                modifier = Modifier
                    .heightIn(min = Sizes.minTouchTarget)
                    .testTag(MedicineHistoryTestTags.PERIOD_PREFIX + period.name),
            ) {
                Text(
                    text = stringResource(period.labelRes()),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/** The headline figure and the two counts it is made of (design D6 item 3). */
@Composable
private fun SummaryCard(history: UsageHistory, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val percentFormat = remember(locale) { NumberFormat.getPercentInstance(locale) }
    val adherence = history.adherencePercent

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = tileContainerColor()),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            if (adherence != null) {
                Text(
                    text = percentFormat.format(adherence / 100.0),
                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag(MedicineHistoryTestTags.ADHERENCE),
                )
                Text(
                    text = stringResource(R.string.usage_history_adherence_caption),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xxl)) {
                CountColumn(
                    value = history.scheduled,
                    label = stringResource(R.string.usage_history_scheduled_label),
                    testTag = MedicineHistoryTestTags.SCHEDULED,
                )
                CountColumn(
                    value = history.taken,
                    label = stringResource(R.string.usage_history_taken_label),
                    testTag = MedicineHistoryTestTags.TAKEN,
                )
            }
        }
    }
}

/** One figure with its label beneath it, read as one thing. */
@Composable
private fun CountColumn(value: Int, label: String, testTag: String, modifier: Modifier = Modifier) {
    Column(
        modifier.testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The chart, its header naming the bucketing, and the records-start note when there is one. */
@Composable
private fun ChartCard(history: UsageHistory, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = tileContainerColor()),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(
                text = stringResource(
                    if (history.period.bucketsByWeek) {
                        R.string.usage_history_by_week
                    } else {
                        R.string.usage_history_by_day
                    },
                ),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .semantics { heading() }
                    .testTag(MedicineHistoryTestTags.CHART_HEADER),
            )

            UsageChart(history)

            history.recordsStartOn?.let { start ->
                Text(
                    text = stringResource(R.string.usage_history_records_start, start.format(dateFormat)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(MedicineHistoryTestTags.RECORDS_START),
                )
            }
        }
    }
}

/**
 * The timing accuracy chart, its own header naming both the chart and its bucketing, and the
 * overall average-deviation figure with its "lower is better" caption (medicine-history-time-
 * deviation design D4).
 *
 * Only shown by the caller when [TimeDeviationHistory.averageMinutes] is non-null; a null average
 * means no dose was taken anywhere in the period, and the whole card is omitted rather than shown
 * with nothing to say.
 */
@Composable
private fun TimeDeviationChartCard(history: TimeDeviationHistory, modifier: Modifier = Modifier) {
    val average = history.averageMinutes

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = tileContainerColor()),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(
                text = stringResource(
                    if (history.period == UsagePeriod.THREE_MONTHS) {
                        R.string.usage_history_timing_by_week
                    } else {
                        R.string.usage_history_timing_by_day
                    },
                ),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .semantics { heading() }
                    .testTag(MedicineHistoryTestTags.TIMING_CHART_HEADER),
            )

            if (average != null) {
                Text(
                    text = pluralStringResource(R.plurals.usage_history_timing_minutes, average, average),
                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag(MedicineHistoryTestTags.TIMING_OVERALL),
                )
                Text(
                    text = stringResource(R.string.usage_history_timing_caption),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            TimeDeviationChart(history)
        }
    }
}

/** The user-facing label of a period. */
fun UsagePeriod.labelRes(): Int = when (this) {
    UsagePeriod.WEEK -> R.string.usage_period_week
    UsagePeriod.MONTH -> R.string.usage_period_month
    UsagePeriod.THREE_MONTHS -> R.string.usage_period_three_months
}

@PreviewLightDark
@Preview(name = "Larger font", fontScale = 1.5f)
@Preview(name = "Largest font", fontScale = 2f)
@Composable
private fun MedicineHistoryFullWeekPreview() {
    PillsnerTheme {
        MedicineHistoryScreen(
            uiState = MedicineHistoryUiState(
                medicineName = "Metoprolol",
                period = UsagePeriod.WEEK,
                history = UsageHistoryPreviewData.fullWeek(),
                timeDeviation = UsageHistoryPreviewData.fullWeekTiming(),
                recentDoses = UsageHistoryPreviewData.recentDoses(),
                isLoading = false,
            ),
            onPeriodSelected = {},
            onDoseSelected = {},
            onCorrectionChoiceSelected = {},
            onCorrectionSaved = {},
            onCorrectionDismissed = {},
            onMessageShown = {},
            onBack = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun MedicineHistorySparseThreeMonthsPreview() {
    PillsnerTheme {
        MedicineHistoryScreen(
            uiState = MedicineHistoryUiState(
                medicineName = "Colecalciferol",
                period = UsagePeriod.THREE_MONTHS,
                history = UsageHistoryPreviewData.sparseThreeMonths(),
                timeDeviation = UsageHistoryPreviewData.sparseThreeMonthsTiming(),
                isLoading = false,
            ),
            onPeriodSelected = {},
            onDoseSelected = {},
            onCorrectionChoiceSelected = {},
            onCorrectionSaved = {},
            onCorrectionDismissed = {},
            onMessageShown = {},
            onBack = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun MedicineHistoryEmptyPreview() {
    PillsnerTheme {
        MedicineHistoryScreen(
            uiState = MedicineHistoryUiState(
                medicineName = "Paracetamol",
                period = UsagePeriod.WEEK,
                history = UsageHistoryPreviewData.empty(),
                isLoading = false,
            ),
            onPeriodSelected = {},
            onDoseSelected = {},
            onCorrectionChoiceSelected = {},
            onCorrectionSaved = {},
            onCorrectionDismissed = {},
            onMessageShown = {},
            onBack = {},
        )
    }
}
