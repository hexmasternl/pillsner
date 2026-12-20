package nl.hexmaster.pillsner.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import nl.hexmaster.pillsner.data.RoomDoseRepository
import nl.hexmaster.pillsner.data.RoomMedicationRepository
import nl.hexmaster.pillsner.domain.model.DoseUnit
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.domain.model.MedicationId
import nl.hexmaster.pillsner.domain.model.NewMedication
import nl.hexmaster.pillsner.domain.model.PlannedDose
import nl.hexmaster.pillsner.domain.model.Prescriber
import nl.hexmaster.pillsner.domain.model.Quantity
import nl.hexmaster.pillsner.domain.repository.ReminderOutcomeUpdate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Spec: dose-records storage and medication-persistence schema version 2. */
@RunWith(AndroidJUnit4::class)
class DoseDaoTest {

    private lateinit var database: PillsnerDatabase
    private lateinit var doses: RoomDoseRepository
    private lateinit var medications: RoomMedicationRepository

    private val today: LocalDate = LocalDate.of(2026, 9, 14)
    private val morning: Instant = Instant.parse("2026-09-14T06:00:00Z")
    private val evening: Instant = Instant.parse("2026-09-14T18:00:00Z")
    private val mg40 = Quantity.of("40", DoseUnit.MILLIGRAM)

    /** Every dose in these tests is stored the evening before it is due, which is the usual case. */
    private val plannedBeforeDue: Instant = Instant.parse("2026-09-13T18:00:00Z")

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PillsnerDatabase::class.java).build()
        doses = RoomDoseRepository(database.doseDao())
        medications = RoomMedicationRepository(database.medicationDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun aPlannedDose_roundTripsWithItsSnapshot() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning, Quantity.of("2.5", DoseUnit.MILLILITRE))), plannedAt = plannedBeforeDue)

        val stored = doses.pending().single()
        assertEquals(id, stored.medicationId)
        assertEquals("Ibuprofen", stored.medicationName)
        assertEquals(Quantity.of("2.5", DoseUnit.MILLILITRE), stored.amount)
        assertEquals(BigDecimal("2.5"), stored.amount.value)
        assertEquals(morning, stored.scheduledAt)
        assertTrue(stored.isPending)
    }

    @Test
    fun insertingTheSamePlannedDoseTwice_changesNothing() = runBlocking {
        val id = medications.add(medication())

        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)

        assertEquals(1, doses.pending().size)
    }

    @Test
    fun recordingAnOutcome_takesTheDoseOutOfPendingAndClearsItsSnooze() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        val dose = doses.pending().single()
        doses.setSnooze(dose.id, morning.plusSeconds(900))

        doses.recordIntake(dose.id, IntakeOutcome.TAKEN, morning.plusSeconds(60))

        assertEquals(emptyList<Any>(), doses.pending())
        val stored = checkNotNull(doses.get(dose.id))
        assertEquals(IntakeOutcome.TAKEN, stored.intake?.outcome)
        assertEquals(morning.plusSeconds(60), stored.intake?.recordedAt)
        assertNull(stored.snoozedUntil)
    }

    @Test
    fun deletingTheMedication_leavesTheDoseWithoutLosingItsHistory() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)

        // Nothing in the app deletes a medicine; the nullable reference is what would keep the
        // history readable if a row ever did vanish, so it is exercised through raw SQL.
        database.openHelper.writableDatabase.execSQL("DELETE FROM medications WHERE id = ${id.value}")

        val stored = doses.pending().single()
        assertNull(stored.medicationId)
        assertEquals("Ibuprofen", stored.medicationName)
        assertEquals(mg40, stored.amount)
    }

    @Test
    fun withdrawingPlannedDoses_leavesRemindedAndAnsweredOnesAlone() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(
            listOf(planned(id, morning), planned(id, evening), planned(id, evening.plusSeconds(3600))),
            plannedAt = plannedBeforeDue,
        )
        val all = doses.pending()
        doses.recordReminded(all[0].id, morning, countsAsRepeat = false)
        doses.recordIntake(all[1].id, IntakeOutcome.SKIPPED, evening)

        val withdrawn = doses.withdrawPlanned(
            from = morning.minusSeconds(86_400),
            to = evening.plusSeconds(86_400),
            planned = mapOf(id to emptyList()),
            includeReminded = false,
        )

        // The reminded one survives; the answered one is not pending; the merely planned one is gone.
        assertEquals(listOf(morning), doses.pending().map { it.scheduledAt })
        assertEquals(IntakeOutcome.SKIPPED, doses.get(all[1].id)?.intake?.outcome)
        assertEquals(listOf(all[2].id), withdrawn)
    }

    @Test
    fun withdrawingPlannedDoses_takesARemindedOneWhenTheUserChangedTheMedicine() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning), planned(id, evening)), plannedAt = plannedBeforeDue)
        val all = doses.pending()
        doses.recordReminded(all[0].id, morning, countsAsRepeat = false)
        doses.recordIntake(all[1].id, IntakeOutcome.TAKEN, evening)

        val withdrawn = doses.withdrawPlanned(
            from = morning.minusSeconds(86_400),
            to = evening.plusSeconds(86_400),
            planned = mapOf(id to emptyList()),
            includeReminded = true,
        )

        // The reminded one goes; the answered one is history and stays under either mode.
        assertEquals(listOf(all[0].id), withdrawn)
        assertEquals(emptyList<Instant>(), doses.pending().map { it.scheduledAt })
        assertEquals(IntakeOutcome.TAKEN, doses.get(all[1].id)?.intake?.outcome)
    }

    @Test
    fun withdrawingPlannedDoses_keepsTheOnesStillCalledFor() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning), planned(id, evening)), plannedAt = plannedBeforeDue)

        doses.withdrawPlanned(
            from = morning.minusSeconds(86_400),
            to = evening.plusSeconds(86_400),
            planned = mapOf(id to listOf(evening)),
            includeReminded = false,
        )

        assertEquals(listOf(evening), doses.pending().map { it.scheduledAt })
    }

    @Test
    fun withdrawingPlannedDoses_matchesOnTheMedicineAndNotOnTheMomentAlone() = runBlocking {
        val moved = medications.add(medication())
        val unchanged = medications.add(medication())
        doses.insertPlanned(listOf(planned(moved, morning), planned(unchanged, morning)), plannedAt = plannedBeforeDue)

        // One medicine moves off the morning; the other still takes its dose then.
        doses.withdrawPlanned(
            from = morning.minusSeconds(86_400),
            to = evening.plusSeconds(86_400),
            planned = mapOf(moved to listOf(evening), unchanged to listOf(morning)),
            includeReminded = false,
        )

        assertEquals(
            listOf(unchanged to morning),
            doses.pending().map { it.medicationId to it.scheduledAt },
        )
    }

    @Test
    fun withdrawingPlannedDoses_neverTakesADoseWhoseMedicineIsGone() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        // The reference goes null, as in deletingTheMedication_leavesTheDoseWithoutLosingItsHistory.
        database.openHelper.writableDatabase.execSQL("DELETE FROM medications WHERE id = ${id.value}")

        val withdrawn = doses.withdrawPlanned(
            from = morning.minusSeconds(86_400),
            to = evening.plusSeconds(86_400),
            planned = mapOf(id to emptyList()),
            includeReminded = true,
        )

        assertEquals(emptyList<Any>(), withdrawn)
        assertEquals(listOf(morning), doses.pending().map { it.scheduledAt })
    }

    @Test
    fun refreshingSnapshots_updatesAPendingDoseAndLeavesAnAnsweredOneAlone() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning), planned(id, evening)), plannedAt = plannedBeforeDue)
        val answered = doses.pending().first { it.scheduledAt == morning }
        doses.recordIntake(answered.id, IntakeOutcome.TAKEN, morning)

        val renamed = Quantity.of("1", DoseUnit.TABLET)
        doses.refreshSnapshots(
            listOf(
                PlannedDose(id, "Ibuprofen 400", renamed, morning),
                PlannedDose(id, "Ibuprofen 400", renamed, evening),
            ),
        )

        val stillPending = doses.pending().single()
        assertEquals("Ibuprofen 400", stillPending.medicationName)
        assertEquals(renamed, stillPending.amount)

        val history = doses.get(answered.id)!!
        assertEquals("Ibuprofen", history.medicationName)
        assertEquals(mg40, history.amount)
    }

    @Test
    fun theNextDoseOfAMedicine_isFound() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning), planned(id, evening)), plannedAt = plannedBeforeDue)

        assertEquals(evening, doses.nextScheduledAtAfter(id, morning))
        assertNull(doses.nextScheduledAtAfter(id, evening))
    }

    @Test
    fun thePendingStream_reEmitsWhenADoseIsAdded() = runBlocking {
        val id = medications.add(medication())
        assertEquals(emptyList<Any>(), doses.observePending().first())

        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)

        assertEquals(listOf(morning), doses.observePending().first().map { it.scheduledAt })
    }

    @Test
    fun thePendingStream_reEmitsWhenASnapshotIsRefreshed() = runBlocking {
        // This is what carries a rename to the Home screen while the user is looking at it.
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        assertEquals("Ibuprofen", doses.observePending().first().single().medicationName)

        doses.refreshSnapshots(listOf(PlannedDose(id, "Ibuprofen 400", mg40, morning)))

        assertEquals("Ibuprofen 400", doses.observePending().first().single().medicationName)
    }

    @Test
    fun pendingDosesComeBackSoonestFirst() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, evening), planned(id, morning)), plannedAt = plannedBeforeDue)

        assertEquals(listOf(morning, evening), doses.pending().map { it.scheduledAt })
    }

    @Test
    fun theHistoryOfOneMedicine_holdsOnlyItsOwnDosesInsideTheRange() = runBlocking {
        val mine = medications.add(medication())
        val other = medications.add(medication())
        val earlier = morning.minusSeconds(86_400)
        val later = evening.plusSeconds(86_400)
        doses.insertPlanned(
            listOf(
                planned(mine, earlier),
                planned(mine, morning),
                planned(mine, evening),
                planned(mine, later),
                planned(other, morning),
            ),
            plannedAt = plannedBeforeDue,
        )
        // One answered and one still unanswered, so both kinds have to come back.
        doses.recordIntake(doses.pending().first { it.scheduledAt == morning && it.medicationId == mine }.id, IntakeOutcome.TAKEN, morning)

        val history = doses.observeHistoryFor(mine, morning, later).first()

        assertEquals(listOf(morning, evening), history.map { it.scheduledAt })
        assertEquals(IntakeOutcome.TAKEN, history[0].intake?.outcome)
        assertNull(history[1].intake)
    }

    @Test
    fun theEarliestRecordedMoment_isTheOldestStoredDose() = runBlocking {
        val id = medications.add(medication())
        val withoutDoses = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, evening), planned(id, morning)), plannedAt = plannedBeforeDue)

        assertEquals(morning, doses.earliestScheduledAt(id))
        assertNull(doses.earliestScheduledAt(withoutDoses))
    }

    @Test
    fun observingOneDose_followsItUntilItIsGone() = runBlocking {
        val medicationId = medications.add(medication())
        doses.insertPlanned(listOf(planned(medicationId, morning)), plannedAt = plannedBeforeDue)
        val id = doses.pending().single().id

        assertEquals(morning, doses.observe(id).first()?.scheduledAt)

        doses.recordIntake(id, IntakeOutcome.TAKEN, morning)
        assertEquals(IntakeOutcome.TAKEN, doses.observe(id).first()?.intake?.outcome)

        // Withdrawn by a refresh after the user changed the medicine: the stream says so with null
        // rather than stalling on the last thing it saw.
        database.doseDao().deleteByIds(listOf(id.value))
        assertNull(doses.observe(id).first())
    }

    @Test
    fun aFreshDose_hasNotBeenAskedAboutAgain() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)

        val fresh = doses.pending().single()
        assertEquals(0, fresh.reminderCount)
        assertNull(fresh.lastRemindedAt)
    }

    @Test
    fun aRepeatMovesTheAnchorButNeverTheMomentTheUserWasFirstTold() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        val dose = doses.pending().single()

        doses.recordReminded(dose.id, morning, countsAsRepeat = false)
        doses.recordReminded(dose.id, morning.plusSeconds(900), countsAsRepeat = true)

        val repeated = doses.pending().single()
        assertEquals(morning, repeated.firstRemindedAt)
        assertEquals(morning.plusSeconds(900), repeated.lastRemindedAt)
        assertEquals(1, repeated.reminderCount)
    }

    @Test
    fun eachRepeatCountsOnce() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        val dose = doses.pending().single()

        doses.recordReminded(dose.id, morning, countsAsRepeat = true)
        doses.recordReminded(dose.id, morning, countsAsRepeat = true)

        assertEquals(2, doses.pending().single().reminderCount)
    }

    @Test
    fun aSnoozePutsTheRepeatsBackToTheStart() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        val dose = doses.pending().single()
        repeat(3) { doses.recordReminded(dose.id, morning, countsAsRepeat = true) }

        // "Not yet" is an acknowledgement, so the repeats before it must not count against the user.
        doses.setSnooze(dose.id, evening)

        val snoozed = doses.pending().single()
        assertEquals(0, snoozed.reminderCount)
        assertEquals(evening, snoozed.snoozedUntil)
    }

    @Test
    fun theRepeatCountBelongsToOneDoseOnly() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning), planned(id, evening)), plannedAt = plannedBeforeDue)
        val first = doses.pending().first()

        doses.recordReminded(first.id, morning, countsAsRepeat = true)

        val stored = doses.pending().associateBy { it.scheduledAt }
        assertEquals(1, stored.getValue(morning).reminderCount)
        assertEquals(0, stored.getValue(evening).reminderCount)
    }

    @Test
    fun applyingReminderOutcomes_recordsEachRowInOneBatchAndClearsSnoozeWhereAsked() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning), planned(id, evening)), plannedAt = plannedBeforeDue)
        val all = doses.pending()
        doses.setSnooze(all[1].id, evening.plusSeconds(900))

        doses.applyReminderOutcomes(
            listOf(
                ReminderOutcomeUpdate(all[0].id, morning, countsAsRepeat = false, clearsSnooze = false),
                ReminderOutcomeUpdate(all[1].id, evening, countsAsRepeat = false, clearsSnooze = true),
            ),
        )

        val updated = doses.pending().associateBy { it.id }
        val unsnoozed = updated.getValue(all[0].id)
        assertEquals(morning, unsnoozed.firstRemindedAt)
        assertEquals(morning, unsnoozed.lastRemindedAt)
        assertEquals(0, unsnoozed.reminderCount)

        val wasSnoozed = updated.getValue(all[1].id)
        assertEquals(evening, wasSnoozed.firstRemindedAt)
        assertNull("The snooze this row asked to clear is gone", wasSnoozed.snoozedUntil)
        assertEquals("Clearing a snooze also resets the repeat count", 0, wasSnoozed.reminderCount)
    }

    @Test
    fun applyingReminderOutcomes_countsARepeatWhenTheUpdateSaysSo() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        val dose = doses.pending().single()
        doses.recordReminded(dose.id, morning, countsAsRepeat = false)

        doses.applyReminderOutcomes(
            listOf(
                ReminderOutcomeUpdate(dose.id, morning.plusSeconds(900), countsAsRepeat = true, clearsSnooze = false),
            ),
        )

        val repeated = doses.pending().single()
        assertEquals("The first-told moment never moves", morning, repeated.firstRemindedAt)
        assertEquals(morning.plusSeconds(900), repeated.lastRemindedAt)
        assertEquals(1, repeated.reminderCount)
    }

    @Test
    fun deletingHistoryBeforeACutoff_removesOnlyTheOlderRows() = runBlocking {
        val id = medications.add(medication())
        val old = morning.minusSeconds(400L * 86_400)
        doses.insertPlanned(listOf(planned(id, old), planned(id, morning)), plannedAt = plannedBeforeDue)
        doses.recordIntake(doses.pending().first { it.scheduledAt == old }.id, IntakeOutcome.TAKEN, old)

        val purged = doses.deleteHistoryBefore(cutoff = morning.minusSeconds(86_400))

        assertEquals(1, purged)
        assertEquals(listOf(morning), doses.observeHistoryFor(id, old.minusSeconds(1), morning.plusSeconds(1)).first().map { it.scheduledAt })
    }

    @Test
    fun deletingHistoryBeforeACutoff_dropsThePurgedDosesDraws_andLeavesTheBatchAsItIs() = runBlocking {
        val id = medications.add(medication())
        val old = morning.minusSeconds(400L * 86_400)
        doses.insertPlanned(listOf(planned(id, old), planned(id, morning)), plannedAt = plannedBeforeDue)
        val (oldDose, recentDose) = doses.pending()
        database.stockBatchDao().insert(
            StockBatchEntity(
                medicationId = id.value,
                remainingValue = BigDecimal("920"),
                remainingUnit = DoseUnit.MILLIGRAM.name,
                strengthPerUnit = BigDecimal.ONE,
                expiryDate = LocalDate.of(2027, 6, 30),
                addedAt = old,
            ),
        )
        val batchId = database.stockBatchDao().batches(id.value).single().id
        database.stockDrawDao().insert(
            listOf(oldDose.id, recentDose.id).map {
                StockDrawEntity(it.value, batchId, BigDecimal("40"), DoseUnit.MILLIGRAM.name)
            },
        )

        doses.deleteHistoryBefore(cutoff = morning.minusSeconds(86_400))

        assertTrue("No draw outlives its dose", database.stockDrawDao().drawsFor(oldDose.id.value).isEmpty())
        assertEquals(1, database.stockDrawDao().drawsFor(recentDose.id.value).size)
        assertEquals("A purge is not a correction", BigDecimal("920"), database.stockBatchDao().get(batchId)?.remainingValue)
    }

    @Test
    fun deletingHistoryBeforeACutoff_isANoOpWhenNothingQualifies() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)

        val purged = doses.deleteHistoryBefore(cutoff = morning.minusSeconds(86_400))

        assertEquals(0, purged)
        assertEquals(1, doses.pending().size)
    }

    @Test
    fun deletingHistoryBeforeACutoff_neverTouchesTheMedicationRow() = runBlocking {
        val id = medications.add(medication())
        val old = morning.minusSeconds(400L * 86_400)
        doses.insertPlanned(listOf(planned(id, old)), plannedAt = plannedBeforeDue)
        doses.recordIntake(doses.pending().single().id, IntakeOutcome.TAKEN, old)

        doses.deleteHistoryBefore(cutoff = morning)

        assertEquals("Ibuprofen", medications.get(id)?.name)
    }

    @Test
    fun deleteHistoryBeforeQuery_usesTheScheduledAtIndex() = runBlocking {
        val plan = database.openHelper.writableDatabase
            .query("EXPLAIN QUERY PLAN DELETE FROM doses WHERE scheduled_at < 0")
            .use { cursor ->
                val detail = cursor.getColumnIndexOrThrow("detail")
                buildString {
                    while (cursor.moveToNext()) appendLine(cursor.getString(detail))
                }
            }

        assertTrue(
            "Expected the doses(scheduled_at) index in the query plan, got:\n$plan",
            plan.contains("index_doses_scheduled_at"),
        )
    }

    @Test
    fun hasAnyDose_reflectsWhetherAnythingHasEverBeenStored() = runBlocking {
        assertFalse(doses.hasAnyDose())

        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        assertTrue(doses.hasAnyDose())

        database.doseDao().deleteAll()
        assertFalse(doses.hasAnyDose())
    }

    @Test
    fun latestKnownMoment_isTheMostRecentPlannedAtOfAnAnsweredDoseOnly() = runBlocking {
        assertNull(doses.latestKnownMoment())

        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        // Still pending: a legacy, migration-backfilled row could have planned_at set to its own
        // (possibly still-future) scheduled_at, so a pending row must never be trusted evidence.
        assertNull(
            "A pending dose must not count as independent evidence of 'now'",
            doses.latestKnownMoment(),
        )

        val answered = doses.pending().single()
        doses.recordIntake(answered.id, IntakeOutcome.TAKEN, morning)
        assertEquals(plannedBeforeDue, doses.latestKnownMoment())

        // A later-answered dose moves the floor forward, regardless of its own scheduled_at, which
        // is not what latestKnownMoment tracks.
        val laterPlanning = plannedBeforeDue.plusSeconds(3_600)
        doses.insertPlanned(listOf(planned(id, evening)), plannedAt = laterPlanning)
        val laterDose = doses.pending().single()
        doses.recordIntake(laterDose.id, IntakeOutcome.TAKEN, evening)
        assertEquals(laterPlanning, doses.latestKnownMoment())
    }

    @Test
    fun pendingQuery_usesTheOutcomeScheduledAtIndex() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)

        val plan = database.openHelper.writableDatabase
            .query("EXPLAIN QUERY PLAN SELECT * FROM doses WHERE outcome IS NULL ORDER BY scheduled_at ASC")
            .use { cursor ->
                val detail = cursor.getColumnIndexOrThrow("detail")
                buildString {
                    while (cursor.moveToNext()) appendLine(cursor.getString(detail))
                }
            }

        assertTrue(
            "Expected the doses(outcome, scheduled_at) index in the query plan, got:\n$plan",
            plan.contains("index_doses_outcome_scheduled_at"),
        )
    }

    @Test
    fun correctingAnAnsweredDose_whileItIsStillWhatWasSeen_changesItAndMarksIt() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        val doseId = doses.pending().single().id
        doses.recordIntake(doseId, IntakeOutcome.MISSED, morning.plusSeconds(3_600))
        val correctedAt = evening.plusSeconds(60)

        val changed = database.doseDao().correctIntake(
            id = doseId.value,
            expected = IntakeOutcome.MISSED.name,
            outcome = IntakeOutcome.TAKEN.name,
            recordedAt = morning,
            correctedAt = correctedAt,
        )

        assertEquals(1, changed)
        val row = checkNotNull(database.doseDao().get(doseId.value))
        assertEquals(IntakeOutcome.TAKEN.name, row.outcome)
        assertEquals(morning, row.recordedAt)
        assertEquals(correctedAt, row.correctedAt)
    }

    @Test
    fun correctingAgainstAStaleOutcome_updatesNoRow() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        val doseId = doses.pending().single().id
        val skippedAt = morning.plusSeconds(600)
        // The sheet was opened while the dose read missed; it has been answered skipped since.
        doses.recordIntake(doseId, IntakeOutcome.SKIPPED, skippedAt)

        val changed = database.doseDao().correctIntake(
            id = doseId.value,
            expected = IntakeOutcome.MISSED.name,
            outcome = IntakeOutcome.TAKEN.name,
            recordedAt = morning,
            correctedAt = evening,
        )

        assertEquals(0, changed)
        val row = checkNotNull(database.doseDao().get(doseId.value))
        assertEquals(IntakeOutcome.SKIPPED.name, row.outcome)
        assertEquals(skippedAt, row.recordedAt)
        assertNull(row.correctedAt)
    }

    @Test
    fun aCorrectionThroughTheRepository_readsBackWithItsCorrectedMoment() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        val doseId = doses.pending().single().id
        doses.recordIntake(doseId, IntakeOutcome.TAKEN, morning.plusSeconds(720))

        val applied = doses.correctIntake(doseId, IntakeOutcome.TAKEN, IntakeOutcome.SKIPPED, evening, evening)
        val stale = doses.correctIntake(doseId, IntakeOutcome.TAKEN, IntakeOutcome.SKIPPED, evening, evening)

        assertTrue(applied)
        assertFalse(stale)
        val intake = checkNotNull(doses.get(doseId)?.intake)
        assertEquals(IntakeOutcome.SKIPPED, intake.outcome)
        assertEquals(evening, intake.recordedAt)
        assertEquals(evening, intake.correctedAt)
    }

    @Test
    fun correctingAPendingDose_updatesNoRow() = runBlocking {
        val id = medications.add(medication())
        doses.insertPlanned(listOf(planned(id, morning)), plannedAt = plannedBeforeDue)
        val doseId = doses.pending().single().id

        val changed = database.doseDao().correctIntake(
            id = doseId.value,
            expected = IntakeOutcome.MISSED.name,
            outcome = IntakeOutcome.SKIPPED.name,
            recordedAt = evening,
            correctedAt = evening,
        )

        assertEquals("A null outcome never equals the expected one", 0, changed)
        assertTrue(checkNotNull(doses.get(doseId)).isPending)
    }

    private fun medication() = NewMedication(
        name = "Ibuprofen",
        defaultDose = mg40,
        usedSince = today,
        useUntil = null,
        prescribedBy = Prescriber.GENERAL_PRACTITIONER,
        schedules = emptyList(),
    )

    private fun planned(id: MedicationId, at: Instant, amount: Quantity = mg40) = PlannedDose(
        medicationId = id,
        medicationName = "Ibuprofen",
        amount = amount,
        scheduledAt = at,
    )
}
