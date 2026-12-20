package nl.hexmaster.pillsner.domain.intake

import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import nl.hexmaster.pillsner.data.InMemoryDoseRepository
import nl.hexmaster.pillsner.data.InMemoryMedicationRepository
import nl.hexmaster.pillsner.data.InMemoryTransactionRunner
import nl.hexmaster.pillsner.data.stock.InMemoryStockBatchRepository
import nl.hexmaster.pillsner.data.stock.InMemoryStockWarningQueue
import nl.hexmaster.pillsner.data.wear.DoseSyncPublisher
import nl.hexmaster.pillsner.data.wear.SyncTarget
import nl.hexmaster.pillsner.domain.MutableTestClock
import nl.hexmaster.pillsner.domain.model.Dose
import nl.hexmaster.pillsner.domain.model.DoseId
import nl.hexmaster.pillsner.domain.model.DoseUnit
import nl.hexmaster.pillsner.domain.model.Intake
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.domain.model.MedicationId
import nl.hexmaster.pillsner.domain.model.Quantity
import nl.hexmaster.pillsner.domain.model.Schedule
import nl.hexmaster.pillsner.domain.model.StockBatch
import nl.hexmaster.pillsner.domain.model.StockBatchId
import nl.hexmaster.pillsner.domain.model.TestFixtures
import nl.hexmaster.pillsner.domain.model.TestFixtures.mg40
import nl.hexmaster.pillsner.domain.model.TestFixtures.oneTablet
import nl.hexmaster.pillsner.domain.repository.BatchDraw
import nl.hexmaster.pillsner.domain.scheduling.MarkMissedDoses
import nl.hexmaster.pillsner.domain.scheduling.SchedulingTestSupport.amsterdam
import nl.hexmaster.pillsner.domain.scheduling.SchedulingTestSupport.at
import nl.hexmaster.pillsner.domain.scheduling.SchedulingTestSupport.today
import nl.hexmaster.pillsner.domain.stock.ConsumeStockOnTaken
import nl.hexmaster.pillsner.domain.stock.EvaluateStockWarning
import nl.hexmaster.pillsner.domain.stock.ProjectWeeklyUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Spec: intake-correction. A mis-tapped answer, or a dose taken but never confirmed, can be put
 * right afterwards, and "I didn't take it" is a skip rather than a miss.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CorrectIntakeTest {

    private val now = at(hour = 15)
    private val clock = MutableTestClock(now, amsterdam)
    private val yesterday = today.minusDays(1)
    private val medicationId = MedicationId(1)

    private val medications = InMemoryMedicationRepository()
    private val warnings = InMemoryStockWarningQueue()

    // --- The two outcomes -----------------------------------------------------------------------

    @Test
    fun `a missed dose corrected with I took it is taken at its scheduled moment`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled)))

        correctWith(doses)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = now)

        val intake = doses.get(DoseId(1))?.intake
        assertEquals(IntakeOutcome.TAKEN, intake?.outcome)
        assertEquals(scheduled, intake?.recordedAt)
    }

    @Test
    fun `a taken dose corrected with I didn't take it is skipped, not missed`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(
            listOf(answeredDose(1, scheduled, IntakeOutcome.TAKEN, at(date = yesterday, hour = 8, minute = 12))),
        )

        correctWith(doses)(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.TAKEN, openedAt = now)

        assertEquals(IntakeOutcome.SKIPPED, doses.get(DoseId(1))?.intake?.outcome)
    }

    @Test
    fun `a skipped dose corrected with I took it is taken at its scheduled moment`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(
            listOf(answeredDose(1, scheduled, IntakeOutcome.SKIPPED, at(date = yesterday, hour = 9))),
        )

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.SKIPPED, openedAt = now)

        assertEquals(CorrectionResult.Corrected, result)
        assertEquals(Intake(IntakeOutcome.TAKEN, scheduled, correctedAt = now), doses.get(DoseId(1))?.intake)
    }

    @Test
    fun `I didn't take it is recorded skipped at the moment of the correction`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(
            listOf(answeredDose(1, scheduled, IntakeOutcome.TAKEN, at(date = yesterday, hour = 8, minute = 12))),
        )

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.TAKEN, openedAt = now)

        assertEquals(CorrectionResult.Corrected, result)
        assertEquals(Intake(IntakeOutcome.SKIPPED, now, correctedAt = now), doses.get(DoseId(1))?.intake)
    }

    @Test
    fun `a missed dose corrected with I didn't take it is skipped`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled)))

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.MISSED, openedAt = now)

        assertEquals(CorrectionResult.Corrected, result)
        assertEquals(IntakeOutcome.SKIPPED, doses.get(DoseId(1))?.intake?.outcome)
    }

    // --- Same outcome, and the corrected mark ---------------------------------------------------

    @Test
    fun `I took it on a taken dose changes nothing and does not mark it`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val takenAt = at(date = yesterday, hour = 8, minute = 12)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.TAKEN, takenAt)))
        val stock = stockWith(tabletBatch(1, "20"))
        stock.batches.recordDraws(DoseId(1), listOf(BatchDraw(StockBatchId(1), BigDecimal.ONE, DoseUnit.TABLET)))

        val result = correctWith(doses, stock)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.TAKEN, openedAt = now)

        assertEquals(CorrectionResult.Unchanged, result)
        assertEquals(Intake(IntakeOutcome.TAKEN, takenAt, correctedAt = null), doses.get(DoseId(1))?.intake)
        assertEquals(BigDecimal("20"), stock.remaining(1))
        assertEquals(1, stock.batches.drawsOf(DoseId(1)).size)
    }

    @Test
    fun `I didn't take it on a skipped dose changes nothing and does not mark it`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val skippedAt = at(date = yesterday, hour = 9)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.SKIPPED, skippedAt)))

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.SKIPPED, openedAt = now)

        assertEquals(CorrectionResult.Unchanged, result)
        assertEquals(Intake(IntakeOutcome.SKIPPED, skippedAt, correctedAt = null), doses.get(DoseId(1))?.intake)
    }

    @Test
    fun `a dose corrected again stays marked as corrected`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled)))
        val correct = correctWith(doses)
        correct(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = now)
        clock.advance(Duration.ofMinutes(5))

        correct(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.TAKEN, openedAt = clock.instant())

        val intake = doses.get(DoseId(1))?.intake
        assertEquals(IntakeOutcome.SKIPPED, intake?.outcome)
        assertNotNull("The mark is kept on a later correction", intake?.correctedAt)
    }

    // --- Refusals -------------------------------------------------------------------------------

    @Test
    fun `a dose not answered yet is refused and stays pending`() = runTest {
        val scheduled = at(hour = 14)
        val doses = InMemoryDoseRepository(listOf(pendingDose(1, scheduled)))

        IntakeOutcome.entries.forEach { expected ->
            val result = correctWith(doses)(DoseId(1), CorrectionChoice.TOOK_IT, expected, openedAt = now)

            assertEquals("Expected $expected", CorrectionResult.Changed, result)
        }
        assertNull(doses.get(DoseId(1))?.intake)
    }

    @Test
    fun `a stale expected outcome is refused as changed and writes nothing`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val skippedAt = at(date = yesterday, hour = 9)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.SKIPPED, skippedAt)))
        val stock = stockWith(tabletBatch(1, "20"))

        // The sheet was opened while the dose read missed; it was answered skipped in between.
        val result = correctWith(doses, stock)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = now)

        assertEquals(CorrectionResult.Changed, result)
        assertEquals(Intake(IntakeOutcome.SKIPPED, skippedAt), doses.get(DoseId(1))?.intake)
        assertEquals(BigDecimal("20"), stock.remaining(1))
    }

    @Test
    fun `a dose that is not there is refused as changed`() = runTest {
        val doses = InMemoryDoseRepository()

        val result = correctWith(doses)(DoseId(404), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = now)

        assertEquals(CorrectionResult.Changed, result)
    }

    @Test
    fun `a sheet opened in the future of the clock is refused`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled)))

        val result = correctWith(doses)(
            DoseId(1),
            CorrectionChoice.TOOK_IT,
            IntakeOutcome.MISSED,
            openedAt = now.plusSeconds(60),
        )

        assertEquals(CorrectionResult.NotCorrectable, result)
        assertEquals(IntakeOutcome.MISSED, doses.get(DoseId(1))?.intake?.outcome)
    }

    @Test
    fun `a dose scheduled after the sheet was opened is outside the window`() = runTest {
        // Answered early from the dose detail screen, so it already has an outcome.
        val scheduled = at(hour = 20)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.SKIPPED, at(hour = 14))))

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.SKIPPED, openedAt = now)

        assertEquals(CorrectionResult.NotCorrectable, result)
        assertEquals(IntakeOutcome.SKIPPED, doses.get(DoseId(1))?.intake?.outcome)
    }

    // --- The 14-day window ----------------------------------------------------------------------

    @Test
    fun `a dose three days ago can be corrected`() = runTest {
        val scheduled = at(date = today.minusDays(3), hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.TAKEN, scheduled)))

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.TAKEN, openedAt = now)

        assertEquals(CorrectionResult.Corrected, result)
    }

    @Test
    fun `on 20 October a dose at 00 30 on 7 October can be corrected`() = runTest {
        val opened = at(date = october(20), hour = 12)
        clock.setTo(opened)
        val scheduled = at(date = october(7), hour = 0, minute = 30)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled)))

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = opened)

        assertEquals(CorrectionResult.Corrected, result)
    }

    @Test
    fun `on 20 October a dose at local midnight on 7 October is the first moment of the window`() = runTest {
        val opened = at(date = october(20), hour = 12)
        clock.setTo(opened)
        val scheduled = at(date = october(7), hour = 0)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled)))

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = opened)

        assertEquals(CorrectionResult.Corrected, result)
    }

    @Test
    fun `on 20 October a dose at 23 59 on 6 October cannot be corrected`() = runTest {
        val opened = at(date = october(20), hour = 12)
        clock.setTo(opened)
        val scheduled = at(date = october(6), hour = 23, minute = 59)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.SKIPPED, scheduled)))

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.SKIPPED, openedAt = opened)

        assertEquals(CorrectionResult.NotCorrectable, result)
        assertEquals(IntakeOutcome.SKIPPED, doses.get(DoseId(1))?.intake?.outcome)
    }

    @Test
    fun `a dose that leaves the window while the sheet is open is still corrected`() = runTest {
        val opened = at(date = october(20), hour = 23, minute = 59)
        clock.setTo(at(date = october(21), hour = 0, minute = 1))
        val scheduled = at(date = october(7), hour = 0, minute = 30)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.SKIPPED, scheduled)))

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.SKIPPED, openedAt = opened)

        assertEquals(CorrectionResult.Corrected, result)
        assertEquals(IntakeOutcome.TAKEN, doses.get(DoseId(1))?.intake?.outcome)
    }

    @Test
    fun `after the clocks go back the window still starts at local midnight 13 days earlier`() = runTest {
        // Summer time ended on 25 October 2026. Counting 13 days of 24 hours back from midnight on
        // the 30th would start the window at 01:00 on the 17th and lose this dose.
        val opened = at(date = october(30), hour = 0, minute = 30)
        clock.setTo(opened)
        val scheduled = at(date = october(17), hour = 0, minute = 30)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled)))

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = opened)

        assertEquals(CorrectionResult.Corrected, result)
    }

    @Test
    fun `after the clocks go forward the window does not reach into the evening before`() = runTest {
        // Summer time began on 29 March 2026. Counting 13 days of 24 hours back from midnight on
        // 5 April would start the window at 23:00 on 22 March and take this dose in.
        val opened = at(date = LocalDate.of(2026, 4, 5), hour = 12)
        clock.setTo(opened)
        val scheduled = at(date = LocalDate.of(2026, 3, 22), hour = 23, minute = 30)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled)))

        val result = correctWith(doses)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = opened)

        assertEquals(CorrectionResult.NotCorrectable, result)
    }

    // --- Stock ----------------------------------------------------------------------------------

    @Test
    fun `a missed dose corrected to taken takes it from stock and records the draw`() = runTest {
        val stock = stockWith(tabletBatch(1, "20"))
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled, oneTablet)))

        correctWith(doses, stock)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = now)

        assertEquals(BigDecimal("19"), stock.remaining(1))
        assertEquals(listOf(BatchDraw(StockBatchId(1), BigDecimal.ONE, DoseUnit.TABLET)), stock.batches.drawsOf(DoseId(1)))
    }

    @Test
    fun `a medicine with no stock recorded is unaffected by a correction to taken`() = runTest {
        val stock = stockWith()
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled, oneTablet)))

        val result = correctWith(doses, stock)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = now)

        assertEquals(CorrectionResult.Corrected, result)
        assertTrue(stock.batches.batches(medicationId).isEmpty())
        assertTrue(warnings.observePending().first().isEmpty())
    }

    @Test
    fun `a correction to taken that leaves stock low enqueues the low-stock warning`() = runTest {
        // One tablet a day projects 7 a week; 7 in stock becomes 6 after the correction.
        val stock = stockWith(tabletBatch(1, "7"))
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled, oneTablet)))

        correctWith(doses, stock)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = now)

        assertEquals(setOf(medicationId), warnings.observePending().first().keys)
    }

    @Test
    fun `a correction away from taken gives each batch back exactly what it gave`() = runTest {
        val stock = stockWith(tabletBatch(1, "4"), tabletBatch(2, "29"))
        stock.batches.recordDraws(
            DoseId(1),
            listOf(
                BatchDraw(StockBatchId(1), BigDecimal.ONE, DoseUnit.TABLET),
                BatchDraw(StockBatchId(2), BigDecimal.ONE, DoseUnit.TABLET),
            ),
        )
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(
            listOf(answeredDose(1, scheduled, IntakeOutcome.TAKEN, scheduled, Quantity.of("2", DoseUnit.TABLET))),
        )

        correctWith(doses, stock)(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.TAKEN, openedAt = now)

        assertEquals(BigDecimal("5"), stock.remaining(1))
        assertEquals(BigDecimal("30"), stock.remaining(2))
        assertTrue("The draws are forgotten once returned", stock.batches.drawsOf(DoseId(1)).isEmpty())
    }

    @Test
    fun `a whole pill drawn for a smaller dose comes back as the whole pill`() = runTest {
        // 40 mg doses from 50 mg tablets: taking one breaks into a whole tablet.
        val stock = stockWith(tabletBatch(1, "10", strengthPerUnit = "50"), defaultDose = mg40)
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled, mg40)))
        val correct = correctWith(doses, stock)
        correct(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = now)
        assertEquals(BigDecimal("9"), stock.remaining(1))

        correct(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.TAKEN, openedAt = now)

        assertEquals(BigDecimal("10"), stock.remaining(1))
    }

    @Test
    fun `a batch removed since the take is not refilled and the correction succeeds`() = runTest {
        val stock = stockWith(tabletBatch(1, "4"), tabletBatch(2, "29"))
        stock.batches.recordDraws(DoseId(1), listOf(BatchDraw(StockBatchId(1), BigDecimal.ONE, DoseUnit.TABLET)))
        stock.batches.removeBatch(StockBatchId(1))
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.TAKEN, scheduled, oneTablet)))

        val result = correctWith(doses, stock)(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.TAKEN, openedAt = now)

        assertEquals(CorrectionResult.Corrected, result)
        assertEquals(IntakeOutcome.SKIPPED, doses.get(DoseId(1))?.intake?.outcome)
        assertEquals(listOf(StockBatchId(2)), stock.batches.batches(medicationId).map { it.id })
        assertEquals(BigDecimal("29"), stock.remaining(2))
    }

    @Test
    fun `a dose taken before draws were recorded is corrected and no batch changes`() = runTest {
        val stock = stockWith(tabletBatch(1, "20"))
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.TAKEN, scheduled, oneTablet)))

        val result = correctWith(doses, stock)(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.TAKEN, openedAt = now)

        assertEquals(CorrectionResult.Corrected, result)
        assertEquals(BigDecimal("20"), stock.remaining(1))
    }

    @Test
    fun `missed to skipped touches no stock`() = runTest {
        val stock = stockWith(tabletBatch(1, "20"))
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled, oneTablet)))

        correctWith(doses, stock)(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.MISSED, openedAt = now)

        assertEquals(BigDecimal("20"), stock.remaining(1))
        assertTrue(stock.batches.drawsOf(DoseId(1)).isEmpty())
    }

    // --- The missed rule ------------------------------------------------------------------------

    @Test
    fun `the missed check leaves a corrected dose alone`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled)))
        correctWith(doses)(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.MISSED, openedAt = now)
        clock.advance(Duration.ofDays(1))

        MarkMissedDoses(doses, clock)()

        assertEquals(IntakeOutcome.SKIPPED, doses.get(DoseId(1))?.intake?.outcome)
    }

    // --- No reminder, notification or watch effect ----------------------------------------------

    @Test
    fun `correcting yesterday's dose both ways neither wakes the reminders nor publishes to the watch`() =
        runTest(UnconfinedTestDispatcher()) {
            val stock = stockWith(tabletBatch(1, "20"))
            val scheduled = at(date = yesterday, hour = 8)
            val doses = InMemoryDoseRepository(
                listOf(
                    answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled, oneTablet),
                    // A pending dose for today, so the watch has something it could be sent.
                    pendingDose(2, at(hour = 20), oneTablet),
                ),
            )
            // The wear publisher, as AppContainer starts it, publishing to a recording target.
            val published = mutableListOf<String>()
            DoseSyncPublisher(
                doseRepository = doses,
                target = SyncTarget { published += it },
                amountText = { it.value.toPlainString() },
                languageTag = { "en" },
                clock = clock,
            ).start(backgroundScope)
            // The reminder coordinator schedules alarms and posts or cancels notifications only on
            // a wake, and wakes on its own only when the medicines change. An answer's wake comes
            // through AnswerDose's onAnswered, which CorrectIntake has no counterpart of.
            val reminderWakes = mutableListOf<Any>()
            backgroundScope.launch { medications.observeAll().drop(1).collect { reminderWakes.add(it) } }
            advanceTimeBy(PAST_THE_DEBOUNCE_MILLIS)
            published.clear()
            val correct = correctWith(doses, stock)

            correct(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = now)
            advanceTimeBy(PAST_THE_DEBOUNCE_MILLIS)
            correct(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.TAKEN, openedAt = now)
            advanceTimeBy(PAST_THE_DEBOUNCE_MILLIS)

            assertEquals(IntakeOutcome.SKIPPED, doses.get(DoseId(1))?.intake?.outcome)
            assertEquals("Nothing is published to the watch", emptyList<String>(), published)
            assertEquals("Nothing wakes the reminders", emptyList<Any>(), reminderWakes)
            assertNull("The pending dose is untouched", doses.get(DoseId(2))?.intake)
        }

    // --- Fixtures -------------------------------------------------------------------------------

    private fun october(day: Int): LocalDate = LocalDate.of(2026, 10, day)

    private fun correctWith(doses: InMemoryDoseRepository, stock: Stock = stockWith()) = CorrectIntake(
        doseRepository = doses,
        stockBatchRepository = stock.batches,
        consumeStockOnTaken = stock.consume,
        transactionRunner = InMemoryTransactionRunner(),
        clock = clock,
    )

    /** The made-up medicine, taken one tablet (or [defaultDose]) a day at 08:00, with [batches]. */
    private fun stockWith(vararg batches: StockBatch, defaultDose: Quantity = oneTablet): Stock {
        medications.upsert(
            TestFixtures.medication(
                id = medicationId.value,
                name = MEDICINE,
                defaultDose = defaultDose,
                usedSince = today.minusDays(30),
                schedules = listOf(Schedule.EveryNDays(defaultDose, 1, listOf(TestFixtures.time(8)))),
            ),
        )
        val repository = InMemoryStockBatchRepository(batches.toList())
        val consume = ConsumeStockOnTaken(
            stockBatchRepository = repository,
            medicationRepository = medications,
            stockWarningQueue = warnings,
            evaluateStockWarning = EvaluateStockWarning(medications, repository, ProjectWeeklyUsage(), clock),
        )
        return Stock(repository, consume)
    }

    private class Stock(val batches: InMemoryStockBatchRepository, val consume: ConsumeStockOnTaken) {
        suspend fun remaining(batchId: Long): BigDecimal =
            batches.batches(MedicationId(1)).single { it.id == StockBatchId(batchId) }.remaining
    }

    private fun tabletBatch(id: Long, remaining: String, strengthPerUnit: String = "1") = StockBatch(
        id = StockBatchId(id),
        medicationId = medicationId,
        remaining = BigDecimal(remaining),
        unit = DoseUnit.TABLET,
        strengthPerUnit = BigDecimal(strengthPerUnit),
        // Batch 1 expires first, so FEFO draws from it first.
        expiryDate = LocalDate.of(2030, 1, 1).plusMonths(id),
        addedAt = Instant.EPOCH,
    )

    /** A dose of the made-up medicine, already answered with [outcome] at [recordedAt]. */
    private fun answeredDose(
        id: Long,
        scheduledAt: Instant,
        outcome: IntakeOutcome,
        recordedAt: Instant,
        amount: Quantity = mg40,
    ) = pendingDose(id, scheduledAt, amount).copy(intake = Intake(outcome, recordedAt))

    private fun pendingDose(id: Long, scheduledAt: Instant, amount: Quantity = mg40) = Dose(
        id = DoseId(id),
        medicationId = medicationId,
        medicationName = MEDICINE,
        amount = amount,
        scheduledAt = scheduledAt,
        plannedAt = scheduledAt.minus(Duration.ofHours(12)),
    )

    private companion object {
        const val MEDICINE = "Fictorin"

        /** Longer than the wear publisher's debounce, so anything it would publish has been. */
        const val PAST_THE_DEBOUNCE_MILLIS = 2_000L
    }
}
