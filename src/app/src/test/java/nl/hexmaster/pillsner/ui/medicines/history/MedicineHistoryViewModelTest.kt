package nl.hexmaster.pillsner.ui.medicines.history

import androidx.lifecycle.SavedStateHandle
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import nl.hexmaster.pillsner.data.InMemoryDoseRepository
import nl.hexmaster.pillsner.data.InMemoryMedicationRepository
import nl.hexmaster.pillsner.data.InMemoryTransactionRunner
import nl.hexmaster.pillsner.data.stock.InMemoryStockBatchRepository
import nl.hexmaster.pillsner.data.stock.InMemoryStockWarningQueue
import nl.hexmaster.pillsner.domain.MutableTestClock
import nl.hexmaster.pillsner.domain.history.SummariseTimeDeviation
import nl.hexmaster.pillsner.domain.history.SummariseUsageHistory
import nl.hexmaster.pillsner.domain.intake.CorrectIntake
import nl.hexmaster.pillsner.domain.intake.CorrectionChoice
import nl.hexmaster.pillsner.domain.model.Dose
import nl.hexmaster.pillsner.domain.model.DoseId
import nl.hexmaster.pillsner.domain.model.DoseUnit
import nl.hexmaster.pillsner.domain.model.Intake
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.domain.model.MedicationId
import nl.hexmaster.pillsner.domain.model.NewMedication
import nl.hexmaster.pillsner.domain.model.Prescriber
import nl.hexmaster.pillsner.domain.model.Quantity
import nl.hexmaster.pillsner.domain.model.UsagePeriod
import nl.hexmaster.pillsner.domain.stock.ConsumeStockOnTaken
import nl.hexmaster.pillsner.domain.stock.EvaluateStockWarning
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Choosing a period and keeping that choice (spec: medicine-usage-history), and the Recent doses
 * list with its correction sheet (spec: intake-correction).
 *
 * Rotation keeps the view model itself, so the interesting case is the one process death leaves
 * behind: a brand new view model built from the same `SavedStateHandle` has to come back on the
 * period the user had chosen, and with the correction sheet they had open.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MedicineHistoryViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val amsterdam: ZoneId = ZoneId.of("Europe/Amsterdam")
    private val today: LocalDate = LocalDate.of(2026, 9, 14)
    private val noon: Instant = ZonedDateTime.of(today, LocalTime.NOON, amsterdam).toInstant()
    private val clock = MutableTestClock(noon, amsterdam)

    private val mg40 = Quantity.of("40", DoseUnit.MILLIGRAM)
    private val medications = InMemoryMedicationRepository()
    private var storedId: MedicationId? = null
    private var nextDoseId = 1L

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // --- The period -----------------------------------------------------------------------------

    @Test
    fun `the week period is what the screen opens on`() = runTest {
        val viewModel = viewModel(SavedStateHandle(), dosesLastMonth())

        val state = viewModel.uiState.first { !it.isLoading }

        assertEquals(UsagePeriod.WEEK, state.period)
        assertEquals("Metoprolol", state.medicineName)
        // Two doses in the last seven days, one of them taken.
        assertEquals(2, state.history?.scheduled)
        assertEquals(1, state.history?.taken)
    }

    @Test
    fun `choosing a longer period recomputes the figures`() = runTest {
        val viewModel = viewModel(SavedStateHandle(), dosesLastMonth())
        viewModel.uiState.first { !it.isLoading }

        viewModel.onPeriodSelected(UsagePeriod.MONTH)

        val state = viewModel.uiState.first { it.period == UsagePeriod.MONTH }
        assertEquals(4, state.history?.scheduled)
        assertEquals(3, state.history?.taken)
    }

    @Test
    fun `the chosen period comes back after process death`() = runTest {
        val handle = SavedStateHandle()
        viewModel(handle, dosesLastMonth()).onPeriodSelected(UsagePeriod.THREE_MONTHS)

        // A second view model on the same handle is what the process is restored with.
        val restored = viewModel(handle, dosesLastMonth())

        assertEquals(UsagePeriod.THREE_MONTHS, restored.uiState.first { !it.isLoading }.period)
    }

    @Test
    fun `a medicine that cannot be read closes the screen`() = runTest {
        val handle = SavedStateHandle(mapOf("medicationId" to 404L))
        val doses = InMemoryDoseRepository()
        val viewModel = MedicineHistoryViewModel(
            medicationRepository = medications,
            doseRepository = doses,
            summarise = SummariseUsageHistory(clock) { DayOfWeek.MONDAY },
            summariseTimeDeviation = SummariseTimeDeviation(clock) { DayOfWeek.MONDAY },
            correctIntake = correctIntake(doses),
            savedStateHandle = handle,
            clock = clock,
        )

        assertEquals(MedicineHistoryEffect.OpenFailed, viewModel.effects.first())
    }

    // --- Recent doses ---------------------------------------------------------------------------

    @Test
    fun `recent doses are listed newest first with what became of each`() = runTest {
        val pending = dose(at(today, 11, 0))
        val takenLate = dose(at(today, 8, 0), IntakeOutcome.TAKEN, recordedAt = at(today, 8, 25))
        val skipped = dose(at(today.minusDays(1), 8, 0), IntakeOutcome.SKIPPED)
        val missed = dose(at(today.minusDays(2), 8, 0), IntakeOutcome.MISSED)
        val viewModel = viewModel(SavedStateHandle(), listOf(missed, skipped, takenLate, pending))

        val rows = viewModel.uiState.first { !it.isLoading }.recentDoses

        assertEquals(listOf(pending.id, takenLate.id, skipped.id, missed.id), rows.map { it.doseId })
        assertEquals(
            listOf(null, IntakeOutcome.TAKEN, IntakeOutcome.SKIPPED, IntakeOutcome.MISSED),
            rows.map { it.outcome },
        )
        assertEquals(
            RecentDoseRow(
                doseId = takenLate.id,
                scheduledAt = LocalDateTime.of(today, LocalTime.of(8, 0)),
                amount = mg40,
                outcome = IntakeOutcome.TAKEN,
                takenAt = LocalDateTime.of(today, LocalTime.of(8, 25)),
                difference = TimeDifference.Late(25),
                isCorrected = false,
            ),
            rows[1],
        )
        assertEquals(listOf(false, true, true, true), rows.map { it.isCorrectable })
    }

    @Test
    fun `a taken time is shown to the minute, rounded down`() = runTest {
        val scheduled = at(today, 8, 0)
        val viewModel = viewModel(
            SavedStateHandle(),
            listOf(dose(scheduled, IntakeOutcome.TAKEN, recordedAt = scheduled.plusSeconds(40))),
        )

        val row = viewModel.uiState.first { !it.isLoading }.recentDoses.single()

        assertEquals(LocalDateTime.of(today, LocalTime.of(8, 0)), row.takenAt)
        assertEquals(TimeDifference.OnTime, row.difference)
    }

    @Test
    fun `a dose corrected to taken shows no taken time and says it was corrected`() = runTest {
        val scheduled = at(today.minusDays(1), 8, 0)
        val corrected = dose(scheduled).copy(intake = Intake(IntakeOutcome.TAKEN, scheduled, correctedAt = noon))
        val viewModel = viewModel(SavedStateHandle(), listOf(corrected))

        val row = viewModel.uiState.first { !it.isLoading }.recentDoses.single()

        assertEquals(IntakeOutcome.TAKEN, row.outcome)
        assertNull(row.takenAt)
        assertNull(row.difference)
        assertTrue(row.isCorrected)
    }

    @Test
    fun `a dose corrected to skipped says it was corrected`() = runTest {
        val skipped = dose(at(today.minusDays(1), 8, 0)).copy(
            intake = Intake(IntakeOutcome.SKIPPED, noon, correctedAt = noon),
        )
        val viewModel = viewModel(SavedStateHandle(), listOf(skipped))

        assertTrue(viewModel.uiState.first { !it.isLoading }.recentDoses.single().isCorrected)
    }

    @Test
    fun `a restored dose taken at its scheduled moment reads on time and not corrected`() = runTest {
        val scheduled = at(today.minusDays(1), 8, 0)
        val viewModel = viewModel(SavedStateHandle(), listOf(dose(scheduled, IntakeOutcome.TAKEN)))

        val row = viewModel.uiState.first { !it.isLoading }.recentDoses.single()

        assertEquals(TimeDifference.OnTime, row.difference)
        assertFalse(row.isCorrected)
    }

    @Test
    fun `the list starts at local midnight 13 days ago and stops at now`() = runTest {
        val firstDay = dose(at(today.minusDays(13), 0, 30), IntakeOutcome.MISSED)
        val dayBefore = dose(at(today.minusDays(14), 20, 0), IntakeOutcome.SKIPPED)
        val laterToday = dose(at(today, 20, 0))
        val viewModel = viewModel(SavedStateHandle(), listOf(firstDay, dayBefore, laterToday))

        val rows = viewModel.uiState.first { !it.isLoading }.recentDoses

        assertEquals(listOf(firstDay.id), rows.map { it.doseId })
    }

    @Test
    fun `nothing in the last 14 days gives an empty list`() = runTest {
        val viewModel = viewModel(SavedStateHandle(), listOf(dose(day(20), IntakeOutcome.TAKEN)))

        assertTrue(viewModel.uiState.first { !it.isLoading }.recentDoses.isEmpty())
    }

    @Test
    fun `the list covers the last 14 days whatever the period`() = runTest {
        val viewModel = viewModel(SavedStateHandle(), dosesLastMonth())
        val week = viewModel.uiState.first { !it.isLoading }.recentDoses

        viewModel.onPeriodSelected(UsagePeriod.THREE_MONTHS)

        val threeMonths = viewModel.uiState.first { it.period == UsagePeriod.THREE_MONTHS }
        assertEquals(4, threeMonths.history?.scheduled)
        assertEquals(week, threeMonths.recentDoses)
        // 1, 3 and 12 days ago; 20 days ago is outside the 14 days.
        assertEquals(3, threeMonths.recentDoses.size)
    }

    // --- The time-difference formatter ----------------------------------------------------------

    @Test
    fun `zero minutes and anything under one is on time`() {
        val scheduled = at(today, 8, 0)

        assertEquals(TimeDifference.OnTime, timeDifference(scheduled, scheduled))
        assertEquals(TimeDifference.OnTime, timeDifference(scheduled, scheduled.plusSeconds(40)))
        assertEquals(TimeDifference.OnTime, timeDifference(scheduled, scheduled.minusSeconds(59)))
    }

    @Test
    fun `59 minutes reads in minutes alone, early and late`() {
        val scheduled = at(today, 8, 0)

        val late = timeDifference(scheduled, scheduled.plus(Duration.ofMinutes(59)))
        val early = timeDifference(scheduled, scheduled.minus(Duration.ofMinutes(59)))

        assertEquals(TimeDifference.Late(59), late)
        assertEquals(TimeDifference.Early(59), early)
        assertEquals(0L to 59L, (late as TimeDifference.Off).hours to late.minutes)
    }

    @Test
    fun `just under an hour rounds down to 59 minutes`() {
        val scheduled = at(today, 8, 0)

        assertEquals(TimeDifference.Late(59), timeDifference(scheduled, scheduled.plusSeconds(59 * 60 + 59)))
    }

    @Test
    fun `60 minutes is one hour with no minutes, early and late`() {
        val scheduled = at(today, 8, 0)

        val late = timeDifference(scheduled, scheduled.plus(Duration.ofMinutes(60))) as TimeDifference.Late
        val early = timeDifference(scheduled, scheduled.minus(Duration.ofMinutes(60))) as TimeDifference.Early

        assertEquals(1L to 0L, late.hours to late.minutes)
        assertEquals(1L to 0L, early.hours to early.minutes)
    }

    @Test
    fun `90 minutes is one hour and 30 minutes, early and late`() {
        val scheduled = at(today, 10, 0)

        // The spec's example: scheduled at 10:00, taken at 08:29:30.
        val early = timeDifference(scheduled, scheduled.minusSeconds(90 * 60 + 30)) as TimeDifference.Early
        val late = timeDifference(scheduled, scheduled.plus(Duration.ofMinutes(90))) as TimeDifference.Late

        assertEquals(1L to 30L, early.hours to early.minutes)
        assertEquals(1L to 30L, late.hours to late.minutes)
    }

    @Test
    fun `a difference across the autumn clock change counts real minutes`() {
        // 02:30 summer time and 02:30 winter time on 25 October 2026 are one real hour apart.
        val overlap = ZonedDateTime.of(LocalDate.of(2026, 10, 25), LocalTime.of(2, 30), amsterdam)

        val difference = timeDifference(
            overlap.withEarlierOffsetAtOverlap().toInstant(),
            overlap.withLaterOffsetAtOverlap().toInstant(),
        )

        assertEquals(TimeDifference.Late(60), difference)
    }

    // --- The correction sheet -------------------------------------------------------------------

    @Test
    fun `a taken dose opens with I took it chosen and Save disabled`() = runTest {
        val taken = dose(at(today.minusDays(1), 8, 0), IntakeOutcome.TAKEN)
        val viewModel = viewModel(SavedStateHandle(), listOf(taken))
        viewModel.uiState.first { !it.isLoading }

        viewModel.onDoseSelected(taken.id)

        val sheet = viewModel.uiState.first { it.correctionSheet != null }.correctionSheet
        assertEquals(taken.id, sheet?.dose?.doseId)
        assertEquals(IntakeOutcome.TAKEN, sheet?.expected)
        assertEquals(CorrectionChoice.TOOK_IT, sheet?.choice)
        assertEquals(false, sheet?.canSave)
    }

    @Test
    fun `a skipped dose opens with I didn't take it chosen and Save disabled`() = runTest {
        val skipped = dose(at(today.minusDays(2), 8, 0), IntakeOutcome.SKIPPED)
        val viewModel = viewModel(SavedStateHandle(), listOf(skipped))
        viewModel.uiState.first { !it.isLoading }

        viewModel.onDoseSelected(skipped.id)

        val sheet = viewModel.uiState.first { it.correctionSheet != null }.correctionSheet
        assertEquals(CorrectionChoice.DID_NOT_TAKE_IT, sheet?.choice)
        assertEquals(false, sheet?.canSave)
    }

    @Test
    fun `Save is enabled only while the choice would change the outcome`() = runTest {
        val taken = dose(at(today.minusDays(1), 8, 0), IntakeOutcome.TAKEN)
        val viewModel = viewModel(SavedStateHandle(), listOf(taken))
        viewModel.uiState.first { !it.isLoading }
        viewModel.onDoseSelected(taken.id)

        viewModel.onCorrectionChoiceSelected(CorrectionChoice.DID_NOT_TAKE_IT)
        assertEquals(true, viewModel.uiState.value.correctionSheet?.canSave)

        viewModel.onCorrectionChoiceSelected(CorrectionChoice.TOOK_IT)
        assertEquals(false, viewModel.uiState.value.correctionSheet?.canSave)
    }

    @Test
    fun `a missed dose opens with no choice and Save disabled until one is chosen`() = runTest {
        val missed = dose(at(today.minusDays(1), 8, 0), IntakeOutcome.MISSED)
        val viewModel = viewModel(SavedStateHandle(), listOf(missed))
        viewModel.uiState.first { !it.isLoading }

        viewModel.onDoseSelected(missed.id)
        val opened = viewModel.uiState.first { it.correctionSheet != null }.correctionSheet
        assertNull(opened?.choice)
        assertEquals(false, opened?.canSave)

        viewModel.onCorrectionChoiceSelected(CorrectionChoice.DID_NOT_TAKE_IT)
        assertEquals(true, viewModel.uiState.value.correctionSheet?.canSave)
    }

    @Test
    fun `a dose not answered yet opens no sheet`() = runTest {
        val pending = dose(at(today, 11, 0))
        val viewModel = viewModel(SavedStateHandle(), listOf(pending))
        viewModel.uiState.first { !it.isLoading }

        viewModel.onDoseSelected(pending.id)

        assertNull(viewModel.uiState.value.correctionSheet)
    }

    @Test
    fun `saving a correction closes the sheet and the row and figures follow`() = runTest {
        val missed = dose(at(today.minusDays(1), 8, 0), IntakeOutcome.MISSED)
        val viewModel = viewModel(SavedStateHandle(), listOf(missed))
        viewModel.uiState.first { !it.isLoading }
        viewModel.onDoseSelected(missed.id)
        viewModel.onCorrectionChoiceSelected(CorrectionChoice.TOOK_IT)

        viewModel.onCorrectionSaved()

        val state = viewModel.uiState.value
        assertNull(state.correctionSheet)
        val row = state.recentDoses.single()
        assertEquals(IntakeOutcome.TAKEN, row.outcome)
        assertTrue(row.isCorrected)
        assertEquals(1, state.history?.taken)
        assertEquals(0, state.history?.missed)
        assertNull(state.message)
    }

    @Test
    fun `a dose that changed while the sheet was open is not corrected and the user is told`() = runTest {
        val missed = dose(at(today.minusDays(1), 8, 0), IntakeOutcome.MISSED)
        val doses = InMemoryDoseRepository(listOf(missed))
        val viewModel = viewModel(SavedStateHandle(), doses)
        viewModel.uiState.first { !it.isLoading }
        viewModel.onDoseSelected(missed.id)
        viewModel.onCorrectionChoiceSelected(CorrectionChoice.TOOK_IT)
        // Corrected from somewhere else in between.
        doses.correctIntake(missed.id, IntakeOutcome.MISSED, IntakeOutcome.SKIPPED, noon, noon)

        viewModel.onCorrectionSaved()

        val state = viewModel.uiState.value
        assertEquals(MedicineHistoryMessage.DoseUpdatedInTheMeantime, state.message)
        assertNull(state.correctionSheet)
        assertEquals(IntakeOutcome.SKIPPED, doses.get(missed.id)?.intake?.outcome)
        assertEquals(IntakeOutcome.SKIPPED, state.recentDoses.single().outcome)
    }

    @Test
    fun `a message shown once is gone`() = runTest {
        val missed = dose(at(today.minusDays(1), 8, 0), IntakeOutcome.MISSED)
        val doses = InMemoryDoseRepository(listOf(missed))
        val viewModel = viewModel(SavedStateHandle(), doses)
        viewModel.uiState.first { !it.isLoading }
        viewModel.onDoseSelected(missed.id)
        viewModel.onCorrectionChoiceSelected(CorrectionChoice.TOOK_IT)
        doses.correctIntake(missed.id, IntakeOutcome.MISSED, IntakeOutcome.SKIPPED, noon, noon)
        viewModel.onCorrectionSaved()

        viewModel.onMessageShown()

        assertNull(viewModel.uiState.value.message)
    }

    @Test
    fun `dismissing the sheet changes nothing`() = runTest {
        val skipped = dose(at(today.minusDays(1), 8, 0), IntakeOutcome.SKIPPED)
        val doses = InMemoryDoseRepository(listOf(skipped))
        val viewModel = viewModel(SavedStateHandle(), doses)
        viewModel.uiState.first { !it.isLoading }
        viewModel.onDoseSelected(skipped.id)
        viewModel.onCorrectionChoiceSelected(CorrectionChoice.TOOK_IT)

        viewModel.onCorrectionDismissed()

        assertNull(viewModel.uiState.value.correctionSheet)
        assertEquals(skipped.intake, doses.get(skipped.id)?.intake)
    }

    @Test
    fun `the open sheet comes back after process death with its choice`() = runTest {
        val taken = dose(at(today.minusDays(1), 8, 0), IntakeOutcome.TAKEN)
        val doses = InMemoryDoseRepository(listOf(taken))
        val handle = SavedStateHandle()
        val first = viewModel(handle, doses)
        first.uiState.first { !it.isLoading }
        first.onDoseSelected(taken.id)
        first.onCorrectionChoiceSelected(CorrectionChoice.DID_NOT_TAKE_IT)

        val restored = viewModel(handle, doses)

        val sheet = restored.uiState.first { it.correctionSheet != null }.correctionSheet
        assertEquals(taken.id, sheet?.dose?.doseId)
        assertEquals(IntakeOutcome.TAKEN, sheet?.expected)
        assertEquals(CorrectionChoice.DID_NOT_TAKE_IT, sheet?.choice)
        assertEquals(true, sheet?.canSave)
    }

    @Test
    fun `a restored sheet keeps the moment it was opened, so a dose that left the window still saves`() = runTest {
        // Opened at 23:59 for a dose at 00:30 thirteen days earlier; restored and saved at 00:01.
        clock.setTo(at(today, 23, 59))
        val edge = dose(at(today.minusDays(13), 0, 30), IntakeOutcome.SKIPPED)
        val doses = InMemoryDoseRepository(listOf(edge))
        val handle = SavedStateHandle()
        val first = viewModel(handle, doses)
        first.uiState.first { !it.isLoading }
        first.onDoseSelected(edge.id)
        first.onCorrectionChoiceSelected(CorrectionChoice.TOOK_IT)
        clock.setTo(at(today.plusDays(1), 0, 1))

        val restored = viewModel(handle, doses)
        restored.uiState.first { it.correctionSheet != null }
        restored.onCorrectionSaved()

        assertNull(restored.uiState.value.correctionSheet)
        assertNull(restored.uiState.value.message)
        assertEquals(IntakeOutcome.TAKEN, doses.get(edge.id)?.intake?.outcome)
    }

    // --- The window moving on while the screen is open (review APP-1) ---------------------------

    @Test
    fun `a row that left the window after the screen opened is not offered for correction`() = runTest {
        clock.setTo(at(today, 23, 58))
        val edge = dose(at(today.minusDays(13), 0, 30), IntakeOutcome.SKIPPED)
        val viewModel = viewModel(SavedStateHandle(), listOf(edge))
        viewModel.uiState.first { !it.isLoading }
        clock.setTo(at(today.plusDays(1), 0, 1))

        viewModel.onDoseSelected(edge.id)

        assertNull(viewModel.uiState.value.correctionSheet)
        assertTrue("The row is no longer listed", viewModel.uiState.value.recentDoses.isEmpty())
        assertNull(viewModel.uiState.value.message)
    }

    @Test
    fun `at local midnight the list moves on by a day without a tap`() = runTest {
        clock.setTo(at(today, 23, 58))
        val edge = dose(at(today.minusDays(13), 0, 30), IntakeOutcome.SKIPPED)
        val viewModel = viewModel(SavedStateHandle(), listOf(edge))
        assertEquals(listOf(edge.id), viewModel.uiState.first { !it.isLoading }.recentDoses.map { it.doseId })

        clock.setTo(at(today.plusDays(1), 0, 1))
        advanceTimeBy(Duration.ofMinutes(3).toMillis())

        assertTrue(viewModel.uiState.value.recentDoses.isEmpty())
    }

    @Test
    fun `a save refused because the dose is outside the window is not reported as a change in the meantime`() =
        runTest {
            val skipped = dose(at(today.minusDays(1), 8, 0), IntakeOutcome.SKIPPED)
            val doses = InMemoryDoseRepository(listOf(skipped))
            val viewModel = viewModel(SavedStateHandle(), doses)
            viewModel.uiState.first { !it.isLoading }
            viewModel.onDoseSelected(skipped.id)
            viewModel.onCorrectionChoiceSelected(CorrectionChoice.TOOK_IT)
            // The user sets the device clock back before saving, so the sheet was opened "in the future".
            clock.setTo(at(today, 9, 0))

            viewModel.onCorrectionSaved()

            assertNull(viewModel.uiState.value.correctionSheet)
            assertNull(viewModel.uiState.value.message)
            assertEquals(IntakeOutcome.SKIPPED, doses.get(skipped.id)?.intake?.outcome)
        }

    // --- Helpers --------------------------------------------------------------------------------

    /** Four doses spread over the last month, two of them inside the last week. */
    private suspend fun dosesLastMonth(): List<Dose> = listOf(
        day(20) to IntakeOutcome.TAKEN,
        day(12) to IntakeOutcome.TAKEN,
        day(3) to IntakeOutcome.TAKEN,
        day(1) to IntakeOutcome.MISSED,
    ).map { (at, outcome) -> dose(at, outcome) }

    private suspend fun dose(scheduledAt: Instant, outcome: IntakeOutcome? = null, recordedAt: Instant = scheduledAt) =
        Dose(
            id = DoseId(nextDoseId++),
            medicationId = storedMedicationId(),
            medicationName = "Metoprolol",
            amount = mg40,
            scheduledAt = scheduledAt,
            intake = outcome?.let { Intake(it, recordedAt) },
        )

    /** Eight in the morning, [daysAgo] days before today. */
    private fun day(daysAgo: Long): Instant = at(today.minusDays(daysAgo), 8, 0)

    private fun at(date: LocalDate, hour: Int, minute: Int): Instant =
        ZonedDateTime.of(date, LocalTime.of(hour, minute), amsterdam).toInstant()

    private suspend fun storedMedicationId(): MedicationId {
        storedId?.let { return it }
        val id = medications.add(
            NewMedication(
                name = "Metoprolol",
                defaultDose = mg40,
                usedSince = today.minusMonths(6),
                useUntil = null,
                prescribedBy = Prescriber.GENERAL_PRACTITIONER,
                schedules = emptyList(),
            ),
        )
        storedId = id
        return id
    }

    private fun correctIntake(doses: InMemoryDoseRepository): CorrectIntake {
        val batches = InMemoryStockBatchRepository()
        return CorrectIntake(
            doseRepository = doses,
            stockBatchRepository = batches,
            consumeStockOnTaken = ConsumeStockOnTaken(
                stockBatchRepository = batches,
                medicationRepository = medications,
                stockWarningQueue = InMemoryStockWarningQueue(),
                evaluateStockWarning = EvaluateStockWarning(medications, batches, clock = clock),
            ),
            transactionRunner = InMemoryTransactionRunner(),
            clock = clock,
        )
    }

    private suspend fun TestScope.viewModel(handle: SavedStateHandle, doses: List<Dose>) =
        viewModel(handle, InMemoryDoseRepository(doses))

    /**
     * A view model on [doses], with its state collected for the rest of the test as the screen
     * collects it, so `uiState.value` is always current.
     */
    private suspend fun TestScope.viewModel(handle: SavedStateHandle, doses: InMemoryDoseRepository): MedicineHistoryViewModel {
        val id = storedMedicationId()
        handle["medicationId"] = id.value
        val viewModel = MedicineHistoryViewModel(
            medicationRepository = medications,
            doseRepository = doses,
            summarise = SummariseUsageHistory(clock) { DayOfWeek.MONDAY },
            summariseTimeDeviation = SummariseTimeDeviation(clock) { DayOfWeek.MONDAY },
            correctIntake = correctIntake(doses),
            savedStateHandle = handle,
            clock = clock,
        )
        backgroundScope.launch(dispatcher) { viewModel.uiState.collect {} }
        return viewModel
    }
}
