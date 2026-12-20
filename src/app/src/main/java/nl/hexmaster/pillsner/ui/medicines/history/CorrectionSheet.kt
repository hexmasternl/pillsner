package nl.hexmaster.pillsner.ui.medicines.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import nl.hexmaster.pillsner.R
import nl.hexmaster.pillsner.domain.intake.CorrectionChoice
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.ui.home.IntakeStatusChip
import nl.hexmaster.pillsner.ui.medicines.rememberQuantityFormatter
import nl.hexmaster.pillsner.ui.theme.PillsnerTheme
import nl.hexmaster.pillsner.ui.theme.Sizes
import nl.hexmaster.pillsner.ui.theme.Spacing

/** Test tags for the correction sheet. */
object CorrectionSheetTestTags {
    const val SHEET = "correction_sheet"
    const val TITLE = "correction_sheet_title"
    const val OPTION_PREFIX = "correction_sheet_option_"
    const val SAVE = "correction_sheet_save"
}

/**
 * The sheet that changes one dose's outcome (`medicine-usage-history`, "Correction sheet";
 * intake-correction design D6). Shown exactly while the state holds a sheet. Dismissing it changes
 * nothing; Save is enabled only when the choice would change the outcome.
 *
 * Opened fully expanded, so Save is on screen at the largest font scale without a second drag.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorrectionSheet(
    state: CorrectionSheetUiState,
    onChoiceSelected: (CorrectionChoice) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.testTag(CorrectionSheetTestTags.SHEET),
    ) {
        CorrectionSheetContent(state = state, onChoiceSelected = onChoiceSelected, onSave = onSave)
    }
}

/** The sheet's content: which dose, what it is now, the two answers and Save. */
@Composable
private fun CorrectionSheetContent(
    state: CorrectionSheetUiState,
    onChoiceSelected: (CorrectionChoice) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = state.dose.copy(outcome = state.expected).category

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screenEdge)
            .padding(bottom = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        Text(
            text = stringResource(R.string.usage_history_correction_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .semantics { heading() }
                .testTag(CorrectionSheetTestTags.TITLE),
        )

        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(
                text = state.dose.scheduledAt.asDateAndTime(),
                style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = rememberQuantityFormatter().format(state.dose.amount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IntakeStatusChip(status = current.status, label = stringResource(current.labelRes))
        }

        Column(Modifier.selectableGroup()) {
            CorrectionChoice.entries.forEach { choice ->
                ChoiceRow(
                    choice = choice,
                    selected = state.choice == choice,
                    enabled = !state.isSaving,
                    onSelect = { onChoiceSelected(choice) },
                )
            }
        }

        Button(
            onClick = onSave,
            enabled = state.canSave,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.primaryActionHeight)
                .testTag(CorrectionSheetTestTags.SAVE),
        ) {
            Text(stringResource(R.string.action_save))
        }
    }
}

/** One answer as a radio row: the whole row is the touch target and the one node. */
@Composable
private fun ChoiceRow(
    choice: CorrectionChoice,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.minTouchTarget)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .testTag(CorrectionSheetTestTags.OPTION_PREFIX + choice.name),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Text(
            text = stringResource(choice.labelRes),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

/** "I took it" reuses the reminder's answer, word for word. */
private val CorrectionChoice.labelRes: Int
    get() = when (this) {
        CorrectionChoice.TOOK_IT -> R.string.reminder_action_took_it
        CorrectionChoice.DID_NOT_TAKE_IT -> R.string.usage_history_correction_did_not_take
    }

@PreviewLightDark
@Preview(name = "Largest font", fontScale = 2f)
@Preview(name = "German, largest font", fontScale = 2f, locale = "de")
@Composable
private fun CorrectionSheetSkippedPreview() {
    PillsnerTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            CorrectionSheetContent(
                state = CorrectionSheetUiState(
                    dose = UsageHistoryPreviewData.recentDoses().first { it.outcome == IntakeOutcome.SKIPPED },
                    expected = IntakeOutcome.SKIPPED,
                    choice = CorrectionChoice.TOOK_IT,
                    isSaving = false,
                    canSave = true,
                ),
                onChoiceSelected = {},
                onSave = {},
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun CorrectionSheetMissedPreview() {
    PillsnerTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            CorrectionSheetContent(
                state = CorrectionSheetUiState(
                    dose = UsageHistoryPreviewData.recentDoses().first { it.outcome == IntakeOutcome.MISSED },
                    expected = IntakeOutcome.MISSED,
                    choice = null,
                    isSaving = false,
                    canSave = false,
                ),
                onChoiceSelected = {},
                onSave = {},
            )
        }
    }
}
