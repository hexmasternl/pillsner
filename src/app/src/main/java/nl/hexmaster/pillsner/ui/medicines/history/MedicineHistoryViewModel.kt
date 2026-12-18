package nl.hexmaster.pillsner.ui.medicines.history

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.hexmaster.pillsner.domain.history.SummariseTimeDeviation
import nl.hexmaster.pillsner.domain.history.SummariseUsageHistory
import nl.hexmaster.pillsner.domain.intake.CorrectIntake
import nl.hexmaster.pillsner.domain.intake.CorrectionChoice
import nl.hexmaster.pillsner.domain.intake.CorrectionResult
import nl.hexmaster.pillsner.domain.intake.CorrectionWindow
import nl.hexmaster.pillsner.domain.model.Dose
import nl.hexmaster.pillsner.domain.model.DoseId
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.domain.model.MedicationId
import nl.hexmaster.pillsner.domain.model.UsagePeriod
import nl.hexmaster.pillsner.domain.repository.DoseRepository
import nl.hexmaster.pillsner.domain.repository.MedicationRepository

/**
 * One medicine's record over a chosen period (app-medicine-usage-history design D9), its last 14
 * days of doses, and the sheet that corrects one of them (intake-correction design D6).
 *
 * The windows are resolved once and then held still, so an answer recorded from a notification
 * while the screen is open re-emits the counts and the list without the windows sliding under the
 * reader mid-glance. Saving the correction sheet is the only write. Nothing here logs the
 * medicine's name or amount.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MedicineHistoryViewModel(
    medicationRepository: MedicationRepository,
    private val doseRepository: DoseRepository,
    private val summarise: SummariseUsageHistory,
    private val summariseTimeDeviation: SummariseTimeDeviation,
    private val correctIntake: CorrectIntake,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

    private val medicationId = MedicationId(checkNotNull(savedStateHandle.get<Long>(MEDICATION_ID_ARG)) {
        "The usage history route always carries a medicine"
    })

    private val selectedPeriod = MutableStateFlow(
        savedStateHandle.get<String>(PERIOD_KEY)?.let(UsagePeriod::valueOf) ?: UsagePeriod.WEEK,
    )

    private val medicineName = MutableStateFlow("")

    // A channel, not a shared flow: the read can fail before the screen collects, and that message
    // must still arrive rather than be dropped.
    private val _effects = Channel<MedicineHistoryEffect>(Channel.BUFFERED)
    val effects: Flow<MedicineHistoryEffect> = _effects.receiveAsFlow()

    /** The medicine's oldest recorded moment, read once; null until it is known. */
    private val earliestRecordedAt = MutableStateFlow<Instant?>(null)

    /** The open correction sheet, mirrored in [savedStateHandle] so process death keeps it. */
    private val correctionDraft = MutableStateFlow(restoreDraft())
    private val isSaving = MutableStateFlow(false)
    private val message = MutableStateFlow<MedicineHistoryMessage?>(null)

    private val periodState: Flow<MedicineHistoryUiState> = combine(
        medicineName,
        earliestRecordedAt,
        selectedPeriod.flatMapLatest { period ->
            // Resolved once per selection and then held still: an answer recorded while the screen
            // is open re-emits the counts, but the window does not slide under the reader.
            val from = period.firstDay(LocalDate.now(clock)).atStartOfDay(clock.zone).toInstant()
            doseRepository.observeHistoryFor(medicationId, from, clock.instant())
        },
        selectedPeriod,
    ) { name, earliest, doses, period ->
        MedicineHistoryUiState(
            medicineName = name,
            period = period,
            history = summarise(period, doses, earliest),
            timeDeviation = summariseTimeDeviation(period, doses),
            isLoading = name.isEmpty(),
        )
    }

    /** Asks for the Recent doses window to be worked out again from the clock as it reads now. */
    private val windowRefresh = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * The moments the Recent doses window ends at. Worked out when the list starts being collected,
     * again at every local midnight while it is, and again whenever a tap or a save finds the window
     * has moved on: a list left open overnight, or in the background for days, must not keep
     * offering doses that can no longer be corrected.
     */
    private val recentWindowEnds: Flow<Instant> = merge(
        flow {
            while (true) {
                val now = clock.instant()
                emit(now)
                delay(millisUntilNextLocalMidnight(now))
            }
        },
        windowRefresh.map { clock.instant() },
    )

    /**
     * The last 14 days, the same window a correction is judged in, and independent of the period.
     * Between two window moves it is held still, like the period's window.
     */
    private val recentDoses: Flow<List<RecentDoseRow>> = recentWindowEnds.flatMapLatest { now ->
        doseRepository.observeHistoryFor(medicationId, CorrectionWindow.startAt(now, clock.zone), now)
            .map { doses -> recentDoseRows(doses, clock.zone) }
    }

    /**
     * The sheet follows its dose directly rather than the list, so a restored sheet whose dose has
     * since slid out of the list still shows and saves.
     */
    private val correctionSheet: Flow<CorrectionSheetUiState?> = correctionDraft.flatMapLatest { draft ->
        if (draft == null) {
            flowOf(null)
        } else {
            combine(doseRepository.observe(draft.doseId), isSaving) { dose, saving ->
                dose?.let { sheetFor(draft, it, saving) }
            }
        }
    }

    val uiState: StateFlow<MedicineHistoryUiState> = combine(
        periodState,
        recentDoses,
        correctionSheet,
        message,
    ) { state, recent, sheet, shown ->
        state.copy(recentDoses = recent, correctionSheet = sheet, message = shown)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = MedicineHistoryUiState(period = selectedPeriod.value),
    )

    init {
        viewModelScope.launch {
            val medication = runCatching { medicationRepository.get(medicationId) }.getOrNull()
            if (medication == null) {
                // Medicines are never removed, so this can only be a defect. The id is safe to
                // log; the name and the amount never are.
                Log.d(TAG, "No medicine with id ${medicationId.value} to show a history for")
                _effects.trySend(MedicineHistoryEffect.OpenFailed)
                return@launch
            }
            // How far the records reach first, then the name: the name is what ends the loading
            // state, so by the time the figures appear the records-start note is already settled.
            earliestRecordedAt.value = runCatching { doseRepository.earliestScheduledAt(medicationId) }.getOrNull()
            medicineName.value = medication.name
        }
    }

    /** The user chose another period; the window is resolved again and everything recomputes. */
    fun onPeriodSelected(period: UsagePeriod) {
        savedStateHandle[PERIOD_KEY] = period.name
        selectedPeriod.value = period
    }

    /**
     * The user tapped a Recent doses row. For a dose with an outcome, this opens the correction
     * sheet with the option matching that outcome selected, or no option for a missed dose. A dose
     * not answered yet, or a tap while a sheet is already open or opening, does nothing.
     *
     * The window is checked again at the tap, because the list may have been worked out before a
     * midnight. A dose that has left it opens no sheet, and the list moves on so its row goes.
     */
    fun onDoseSelected(doseId: DoseId) {
        if (correctionDraft.value != null || opening?.isActive == true) return
        val outcome = uiState.value.recentDoses.firstOrNull { it.doseId == doseId }?.outcome ?: return
        opening = viewModelScope.launch {
            val scheduledAt = doseRepository.get(doseId)?.scheduledAt ?: return@launch
            val openedAt = clock.instant()
            if (CorrectionWindow.contains(scheduledAt, openedAt, clock.zone)) {
                setDraft(CorrectionDraft(doseId, outcome, preselectedFor(outcome), openedAt))
            } else {
                windowRefresh.tryEmit(Unit)
            }
        }
    }

    /** The row tap being checked against the window, so a second tap does not open a second sheet. */
    private var opening: Job? = null

    /** The user picked an option on the open sheet. */
    fun onCorrectionChoiceSelected(choice: CorrectionChoice) {
        val draft = correctionDraft.value ?: return
        if (isSaving.value) return
        setDraft(draft.copy(choice = choice))
    }

    /** The user closed the sheet without saving; nothing changes. */
    fun onCorrectionDismissed() {
        if (isSaving.value) return
        setDraft(null)
    }

    /**
     * The user tapped Save. This applies the correction against the outcome the sheet was opened
     * with, judged at the moment it was opened, and then closes the sheet. If the dose changed in
     * the meantime, nothing is applied and [MedicineHistoryMessage.DoseUpdatedInTheMeantime] is
     * shown. A dose that could no longer be corrected, which only happens when the device clock was
     * set back after the sheet opened, is not reported as changed: the sheet closes and the list
     * moves on.
     */
    fun onCorrectionSaved() {
        val draft = correctionDraft.value ?: return
        val choice = draft.choice ?: return
        if (isSaving.value || choice.outcome == draft.expected) return
        isSaving.value = true
        viewModelScope.launch {
            try {
                val result = correctIntake(draft.doseId, choice, draft.expected, draft.openedAt)
                when (result) {
                    CorrectionResult.Changed -> message.value = MedicineHistoryMessage.DoseUpdatedInTheMeantime
                    CorrectionResult.NotCorrectable -> windowRefresh.tryEmit(Unit)
                    CorrectionResult.Corrected, CorrectionResult.Unchanged -> Unit
                }
                setDraft(null)
            } finally {
                isSaving.value = false
            }
        }
    }

    /** The screen has shown [MedicineHistoryUiState.message]. */
    fun onMessageShown() {
        message.value = null
    }

    private fun sheetFor(draft: CorrectionDraft, dose: Dose, saving: Boolean) = CorrectionSheetUiState(
        dose = recentDoseRow(dose, clock.zone),
        expected = draft.expected,
        choice = draft.choice,
        isSaving = saving,
        canSave = !saving && draft.choice != null && draft.choice.outcome != draft.expected,
    )

    /**
     * How long from [now] until the next local midnight in the clock's zone, at least 1 ms. A clock
     * or zone change in between makes this wrong, which a tap or a save then puts right.
     */
    private fun millisUntilNextLocalMidnight(now: Instant): Long {
        val nextMidnight = now.atZone(clock.zone).toLocalDate().plusDays(1).atStartOfDay(clock.zone).toInstant()
        return Duration.between(now, nextMidnight).toMillis().coerceAtLeast(1)
    }

    private fun preselectedFor(outcome: IntakeOutcome): CorrectionChoice? = when (outcome) {
        IntakeOutcome.TAKEN -> CorrectionChoice.TOOK_IT
        IntakeOutcome.SKIPPED -> CorrectionChoice.DID_NOT_TAKE_IT
        IntakeOutcome.MISSED -> null
    }

    private fun setDraft(draft: CorrectionDraft?) {
        savedStateHandle[SHEET_DOSE_ID_KEY] = draft?.doseId?.value
        savedStateHandle[SHEET_EXPECTED_KEY] = draft?.expected?.name
        savedStateHandle[SHEET_CHOICE_KEY] = draft?.choice?.name
        savedStateHandle[SHEET_OPENED_AT_KEY] = draft?.openedAt?.toEpochMilli()
        correctionDraft.value = draft
    }

    private fun restoreDraft(): CorrectionDraft? {
        val doseId = savedStateHandle.get<Long>(SHEET_DOSE_ID_KEY) ?: return null
        val expected = savedStateHandle.get<String>(SHEET_EXPECTED_KEY)?.let(IntakeOutcome::valueOf) ?: return null
        val openedAt = savedStateHandle.get<Long>(SHEET_OPENED_AT_KEY)?.let(Instant::ofEpochMilli) ?: return null
        val choice = savedStateHandle.get<String>(SHEET_CHOICE_KEY)?.let(CorrectionChoice::valueOf)
        return CorrectionDraft(DoseId(doseId), expected, choice, openedAt)
    }

    /** Which dose the open sheet is about, and when it was opened, which is when the window is judged. */
    private data class CorrectionDraft(
        val doseId: DoseId,
        val expected: IntakeOutcome,
        val choice: CorrectionChoice?,
        val openedAt: Instant,
    )

    private companion object {
        const val TAG = "MedicineHistory"
        const val STOP_TIMEOUT_MILLIS = 5_000L

        /** The name navigation gives the route argument of the usage history destination. */
        const val MEDICATION_ID_ARG = "medicationId"

        /** Keeps the chosen period across rotation and process death. */
        const val PERIOD_KEY = "usageHistoryPeriod"

        /** These keep the open correction sheet across process death. */
        const val SHEET_DOSE_ID_KEY = "correctionSheetDoseId"
        const val SHEET_EXPECTED_KEY = "correctionSheetExpected"
        const val SHEET_CHOICE_KEY = "correctionSheetChoice"
        const val SHEET_OPENED_AT_KEY = "correctionSheetOpenedAt"
    }
}
