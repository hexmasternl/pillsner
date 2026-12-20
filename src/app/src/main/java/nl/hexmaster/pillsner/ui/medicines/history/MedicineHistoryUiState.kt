package nl.hexmaster.pillsner.ui.medicines.history

import nl.hexmaster.pillsner.domain.intake.CorrectionChoice
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.domain.model.TimeDeviationHistory
import nl.hexmaster.pillsner.domain.model.UsageHistory
import nl.hexmaster.pillsner.domain.model.UsagePeriod

/**
 * What the usage history screen shows (app-medicine-usage-history design D9; intake-correction
 * design D6). The one thing on it that writes is saving the correction sheet.
 *
 * @property medicineName the name of the medicine whose record this is, empty while it loads.
 * @property history the counts and buckets for [period], or null while the first read is running.
 * @property timeDeviation the timing accuracy record for [period], or null while the first read is
 *   running; its own [TimeDeviationHistory.averageMinutes] being null means no dose was taken in
 *   the period, in which case its chart is omitted.
 * @property recentDoses every dose of the last 14 days, newest first, whatever [period] is. Empty
 *   when nothing was scheduled in them.
 * @property correctionSheet the open correction sheet, or null when none is open.
 * @property message a one-off message to show, then report with `onMessageShown`; null when there
 *   is none.
 */
data class MedicineHistoryUiState(
    val medicineName: String = "",
    val period: UsagePeriod = UsagePeriod.WEEK,
    val history: UsageHistory? = null,
    val timeDeviation: TimeDeviationHistory? = null,
    val isLoading: Boolean = true,
    val recentDoses: List<RecentDoseRow> = emptyList(),
    val correctionSheet: CorrectionSheetUiState? = null,
    val message: MedicineHistoryMessage? = null,
)

/**
 * The correction sheet for one dose (`medicine-usage-history`, "Correction sheet").
 *
 * @property dose the row the sheet was opened from, for its date, time and amount.
 * @property expected the outcome the sheet was opened against, which is the current outcome it
 *   names. Saving changes nothing if the dose no longer has it.
 * @property choice the selected option, or null when none is selected. A missed dose starts with
 *   none.
 * @property isSaving true while a save is running.
 * @property canSave true when Save is enabled: an option is chosen, it would change the outcome,
 *   and no save is running.
 */
data class CorrectionSheetUiState(
    val dose: RecentDoseRow,
    val expected: IntakeOutcome,
    val choice: CorrectionChoice?,
    val isSaving: Boolean,
    val canSave: Boolean,
)

/** A one-off message for the snackbar. */
sealed interface MedicineHistoryMessage {

    /** The dose changed while its sheet was open, so the correction was not applied. */
    data object DoseUpdatedInTheMeantime : MedicineHistoryMessage
}

/** The one thing that can happen to this screen beyond showing a record. */
sealed interface MedicineHistoryEffect {

    /** The medicine could not be read; the screen closes and says so. */
    data object OpenFailed : MedicineHistoryEffect
}
