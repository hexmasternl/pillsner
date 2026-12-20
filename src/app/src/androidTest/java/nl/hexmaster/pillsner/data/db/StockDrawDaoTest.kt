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
import nl.hexmaster.pillsner.data.RoomMedicationRepository
import nl.hexmaster.pillsner.domain.model.DoseUnit
import nl.hexmaster.pillsner.domain.model.MedicationId
import nl.hexmaster.pillsner.domain.model.NewMedication
import nl.hexmaster.pillsner.domain.model.Prescriber
import nl.hexmaster.pillsner.domain.model.Quantity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec: intake-correction, "Taking a dose records what it drew from stock" — the draw ledger is
 * kept with its dose and its batch, and goes with either.
 */
@RunWith(AndroidJUnit4::class)
class StockDrawDaoTest {

    private lateinit var database: PillsnerDatabase
    private lateinit var draws: StockDrawDao

    private val morning: Instant = Instant.parse("2026-09-14T06:00:00Z")
    private val evening: Instant = Instant.parse("2026-09-14T18:00:00Z")

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PillsnerDatabase::class.java).build()
        draws = database.stockDrawDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun theDrawsOfADose_roundTripBatchByBatch() = runBlocking {
        val medicationId = addMedication()
        val dose = addDose(medicationId, morning)
        val sooner = addBatch(medicationId, "0", LocalDate.of(2026, 12, 31))
        val later = addBatch(medicationId, "29", LocalDate.of(2027, 6, 30))

        draws.insert(listOf(draw(dose, sooner, "1"), draw(dose, later, "1")))

        assertEquals(
            listOf(draw(dose, sooner, "1"), draw(dose, later, "1")),
            draws.drawsFor(dose),
        )
    }

    @Test
    fun theDrawsOfOneDose_doNotIncludeAnotherDoseFromTheSameBatch() = runBlocking {
        val medicationId = addMedication()
        val first = addDose(medicationId, morning)
        val second = addDose(medicationId, evening)
        val batch = addBatch(medicationId, "28", LocalDate.of(2027, 6, 30))
        draws.insert(listOf(draw(first, batch, "1"), draw(second, batch, "1")))

        assertEquals(listOf(draw(first, batch, "1")), draws.drawsFor(first))
    }

    @Test
    fun aDecimalAmount_keepsItsExactValue() = runBlocking {
        val medicationId = addMedication()
        val dose = addDose(medicationId, morning)
        val batch = addBatch(medicationId, "97.5", LocalDate.of(2027, 6, 30))

        draws.insert(listOf(StockDrawEntity(dose, batch, BigDecimal("2.50"), DoseUnit.MILLILITRE.name)))

        assertEquals(BigDecimal("2.50"), draws.drawsFor(dose).single().amountValue)
    }

    @Test
    fun forgettingTheDrawsOfADose_leavesOtherDosesDraws() = runBlocking {
        val medicationId = addMedication()
        val first = addDose(medicationId, morning)
        val second = addDose(medicationId, evening)
        val batch = addBatch(medicationId, "28", LocalDate.of(2027, 6, 30))
        draws.insert(listOf(draw(first, batch, "1"), draw(second, batch, "1")))

        draws.deleteFor(first)

        assertTrue(draws.drawsFor(first).isEmpty())
        assertEquals(1, draws.drawsFor(second).size)
    }

    @Test
    fun removingABatch_dropsItsDraws_andKeepsTheOtherBatchesDraws() = runBlocking {
        val medicationId = addMedication()
        val dose = addDose(medicationId, morning)
        val removed = addBatch(medicationId, "0", LocalDate.of(2026, 12, 31))
        val kept = addBatch(medicationId, "29", LocalDate.of(2027, 6, 30))
        draws.insert(listOf(draw(dose, removed, "1"), draw(dose, kept, "1")))

        database.stockBatchDao().delete(removed)

        assertEquals(listOf(draw(dose, kept, "1")), draws.drawsFor(dose))
    }

    @Test
    fun purgingADoseFromHistory_dropsItsDraws() = runBlocking {
        val medicationId = addMedication()
        val old = addDose(medicationId, morning)
        val recent = addDose(medicationId, evening)
        val batch = addBatch(medicationId, "28", LocalDate.of(2027, 6, 30))
        draws.insert(listOf(draw(old, batch, "1"), draw(recent, batch, "1")))

        database.doseDao().deleteHistoryBefore(cutoff = morning.plusSeconds(1))

        assertTrue(draws.drawsFor(old).isEmpty())
        assertEquals(1, draws.count())
    }

    @Test
    fun aDrawForADoseThatIsNotThere_isRejected() = runBlocking {
        val medicationId = addMedication()
        val batch = addBatch(medicationId, "28", LocalDate.of(2027, 6, 30))

        val result = runCatching { draws.insert(listOf(draw(404L, batch, "1"))) }

        assertTrue("The foreign key keeps the ledger honest", result.isFailure)
        assertEquals(0, draws.count())
    }

    private suspend fun addMedication(): MedicationId =
        RoomMedicationRepository(database.medicationDao()).add(
            NewMedication(
                name = "Fictorin",
                defaultDose = Quantity.of("1", DoseUnit.TABLET),
                usedSince = LocalDate.of(2026, 9, 1),
                useUntil = null,
                prescribedBy = Prescriber.GENERAL_PRACTITIONER,
                schedules = emptyList(),
            ),
        )

    private suspend fun addDose(medicationId: MedicationId, scheduledAt: Instant): Long {
        database.doseDao().insertIgnore(
            listOf(
                DoseEntity(
                    medicationId = medicationId.value,
                    medicationName = "Fictorin",
                    amountValue = BigDecimal.ONE,
                    amountUnit = DoseUnit.TABLET.name,
                    scheduledAt = scheduledAt,
                    plannedAt = scheduledAt.minusSeconds(43_200),
                    outcome = "TAKEN",
                    recordedAt = scheduledAt,
                ),
            ),
        )
        return database.doseDao()
            .observeHistoryFor(medicationId.value, scheduledAt, scheduledAt.plusMillis(1))
            .first()
            .single()
            .id
    }

    private suspend fun addBatch(medicationId: MedicationId, remaining: String, expiry: LocalDate): Long {
        database.stockBatchDao().insert(
            StockBatchEntity(
                medicationId = medicationId.value,
                remainingValue = BigDecimal(remaining),
                remainingUnit = DoseUnit.TABLET.name,
                strengthPerUnit = BigDecimal.ONE,
                expiryDate = expiry,
                addedAt = morning,
            ),
        )
        return database.stockBatchDao().batches(medicationId.value).single { it.expiryDate == expiry }.id
    }

    private fun draw(doseId: Long, batchId: Long, amount: String) =
        StockDrawEntity(doseId, batchId, BigDecimal(amount), DoseUnit.TABLET.name)
}
