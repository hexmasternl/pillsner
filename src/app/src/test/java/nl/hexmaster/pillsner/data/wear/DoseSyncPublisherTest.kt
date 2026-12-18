package nl.hexmaster.pillsner.data.wear

import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import nl.hexmaster.pillsner.data.InMemoryDoseRepository
import nl.hexmaster.pillsner.domain.model.DoseUnit
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.domain.model.MedicationId
import nl.hexmaster.pillsner.domain.model.PlannedDose
import nl.hexmaster.pillsner.domain.model.Quantity
import nl.hexmaster.pillsner.shared.wear.SyncedDoses
import nl.hexmaster.pillsner.shared.wear.SyncedMedicineDetails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Spec: the phone publishes its pending doses to the watch whenever they change, in the phone's
 * language. The Data Layer itself is not exercised here — a [SyncTarget] is one method precisely so
 * that what gets published can be read back in a plain unit test.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DoseSyncPublisherTest {

    private val now = Instant.parse("2026-09-13T08:00:00Z")
    private val clock: Clock = Clock.fixed(now, ZoneOffset.UTC)
    private val repository = InMemoryDoseRepository()

    private val published = mutableListOf<SyncedDoses>()
    private val target = SyncTarget { json -> published += checkNotNull(SyncedDoses.decode(json)) }

    private val detailLookups = mutableListOf<MedicationId>()
    private var details: SyncedMedicineDetails? = null

    private fun publisher(
        target: SyncTarget? = this.target,
        languageTag: String = "en",
    ) = DoseSyncPublisher(
        doseRepository = repository,
        target = target,
        amountText = { quantity -> "${quantity.value.toPlainString()} ${quantity.unit.wire(languageTag)}" },
        medicineDetails = { id -> detailLookups += id; details },
        languageTag = { languageTag },
        clock = clock,
    )

    private suspend fun plan(
        name: String,
        minutesFromNow: Long,
        amount: BigDecimal = BigDecimal("400"),
        unit: DoseUnit = DoseUnit.MILLIGRAM,
    ) {
        repository.insertPlanned(
            doses = listOf(
                PlannedDose(
                    medicationId = MedicationId(1),
                    medicationName = name,
                    amount = Quantity(amount, unit),
                    scheduledAt = now.plusSeconds(minutesFromNow * 60),
                ),
            ),
            plannedAt = now.minusSeconds(3600),
        )
    }

    @Test
    fun `every pending dose is published, soonest first`() = runTest {
        plan("Metformin", 180)
        plan("Ibuprofen", 60)

        publisher().publishNow()

        assertEquals(
            listOf("Ibuprofen", "Metformin"),
            published.single().doses.map { it.medicationName },
        )
    }

    @Test
    fun `a dose that was answered is simply not in the next list`() = runTest {
        plan("Ibuprofen", 60)
        plan("Metformin", 180)
        val taken = repository.pending().first()

        repository.recordIntake(taken.id, IntakeOutcome.TAKEN, now)
        publisher().publishNow()

        assertEquals(listOf("Metformin"), published.single().doses.map { it.medicationName })
    }

    @Test
    fun `amounts travel as the phone writes them, in the phone's language`() = runTest {
        plan("Paracetamol", 30, amount = BigDecimal("2"), unit = DoseUnit.TABLET)

        publisher(languageTag = "nl-NL").publishNow()

        val payload = published.single()
        assertEquals("2 tabletten", payload.doses.single().amountText)
        assertEquals("nl-NL", payload.languageTag)
    }

    @Test
    fun `a burst of dose changes produces one publish`() = runTest(UnconfinedTestDispatcher()) {
        publisher().start(backgroundScope)

        plan("Ibuprofen", 60)
        plan("Metformin", 120)
        plan("Simvastatin", 180)
        advanceTimeBy(1_000)

        assertEquals(1, published.size)
        assertEquals(3, published.single().doses.size)
    }

    @Test
    fun `correcting an answered dose leaves the pending list as it was and publishes nothing`() =
        runTest(UnconfinedTestDispatcher()) {
            plan("Ibuprofen", -60)
            plan("Metformin", 120)
            val answered = repository.pending().first()
            repository.recordIntake(answered.id, IntakeOutcome.TAKEN, now)
            publisher().start(backgroundScope)
            advanceTimeBy(1_000)
            published.clear()

            repository.correctIntake(answered.id, IntakeOutcome.TAKEN, IntakeOutcome.SKIPPED, now, now)
            advanceTimeBy(1_000)

            assertTrue("Intake-correction: a correction publishes nothing to the watch", published.isEmpty())
        }

    @Test
    fun `a change to the pending doses after an unchanged write is still published`() =
        runTest(UnconfinedTestDispatcher()) {
            plan("Ibuprofen", -60)
            val answered = repository.pending().first()
            repository.recordIntake(answered.id, IntakeOutcome.TAKEN, now)
            publisher().start(backgroundScope)
            advanceTimeBy(1_000)
            repository.correctIntake(answered.id, IntakeOutcome.TAKEN, IntakeOutcome.SKIPPED, now, now)
            advanceTimeBy(1_000)
            published.clear()

            plan("Metformin", 120)
            advanceTimeBy(1_000)

            assertEquals(listOf("Metformin"), published.single().doses.map { it.medicationName })
        }

    @Test
    fun `a stock change from a correction reaches the watch with the next pending-dose change`() =
        runTest(UnconfinedTestDispatcher()) {
            // Intake-correction, "No watch publication": nothing at the correction, 19 at the next publication.
            details = stockDetails("20 tablets")
            plan("Ibuprofen", -60)
            plan("Ibuprofen", 60)
            val answered = repository.pending().first()
            repository.recordIntake(answered.id, IntakeOutcome.SKIPPED, now)
            publisher().start(backgroundScope)
            advanceTimeBy(1_000)
            published.clear()

            // Corrected to taken, which takes one tablet from stock.
            repository.correctIntake(answered.id, IntakeOutcome.SKIPPED, IntakeOutcome.TAKEN, answered.scheduledAt, now)
            details = stockDetails("19 tablets")
            advanceTimeBy(1_000)
            assertTrue("The correction itself publishes nothing", published.isEmpty())

            plan("Ibuprofen", 780)
            advanceTimeBy(1_000)

            val payload = published.single()
            assertEquals(listOf("Ibuprofen", "Ibuprofen"), payload.doses.map { it.medicationName })
            assertTrue(payload.doses.all { it.details?.stockText == "19 tablets" })
        }

    private fun stockDetails(stockText: String) = SyncedMedicineDetails(
        defaultDoseText = "400 mg",
        scheduleLines = listOf("400 mg twice a day"),
        stockText = stockText,
    )

    @Test
    fun `with no watch to talk to nothing is published and nothing breaks`() = runTest {
        plan("Ibuprofen", 60)

        publisher(target = null).publishNow()

        assertTrue(published.isEmpty())
    }

    @Test
    fun `an empty list is published too, so a watch showing a dose stops showing it`() = runTest {
        publisher().publishNow()

        assertTrue(published.single().doses.isEmpty())
    }

    @Test
    fun `the medicine behind a dose travels with it, looked up once however many doses it has`() =
        runTest {
            details = SyncedMedicineDetails(
                defaultDoseText = "400 mg",
                scheduleLines = listOf("400 mg twice a day"),
                stockText = "24 tablets",
            )
            plan("Ibuprofen", 60)
            plan("Ibuprofen", 780)

            publisher().publishNow()

            val doses = published.single().doses
            assertEquals(2, doses.size)
            assertTrue(doses.all { it.details == details })
            assertEquals("one lookup for the medicine, not one per dose", 1, detailLookups.size)
        }

    @Test
    fun `a dose whose medicine is gone is published without details rather than dropped`() = runTest {
        details = null
        plan("Ibuprofen", 60)

        publisher().publishNow()

        assertNull(published.single().doses.single().details)
    }

    /** Stands in for the phone's plural resources, which a unit test has no resources for. */
    private fun DoseUnit.wire(languageTag: String): String = when (this) {
        DoseUnit.MILLIGRAM -> "mg"
        DoseUnit.TABLET -> if (languageTag.startsWith("nl")) "tabletten" else "tablets"
        else -> name.lowercase()
    }
}
