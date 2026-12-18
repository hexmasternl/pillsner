package nl.hexmaster.pillsner.data.stock

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import nl.hexmaster.pillsner.data.db.StockBatchDao
import nl.hexmaster.pillsner.data.db.StockBatchEntity
import nl.hexmaster.pillsner.data.db.StockDrawDao
import nl.hexmaster.pillsner.data.db.StockDrawEntity
import nl.hexmaster.pillsner.domain.model.DoseId
import nl.hexmaster.pillsner.domain.model.DoseUnit
import nl.hexmaster.pillsner.domain.model.MedicationId
import nl.hexmaster.pillsner.domain.model.Quantity
import nl.hexmaster.pillsner.domain.model.StockBatch
import nl.hexmaster.pillsner.domain.model.StockBatchId
import nl.hexmaster.pillsner.domain.repository.BatchDraw
import nl.hexmaster.pillsner.domain.repository.BatchRemainingUpdate
import nl.hexmaster.pillsner.domain.repository.StockBatchRepository

/**
 * The wired [StockBatchRepository]: every stock batch, and what each taken dose drew from it, kept
 * on the device by Room.
 */
class RoomStockBatchRepository(
    private val dao: StockBatchDao,
    private val drawDao: StockDrawDao,
) : StockBatchRepository {

    override fun observeBatches(medicationId: MedicationId): Flow<List<StockBatch>> =
        dao.observeBatches(medicationId.value).map { rows -> rows.map { it.toDomain() } }

    override suspend fun batches(medicationId: MedicationId): List<StockBatch> =
        dao.batches(medicationId.value).map { it.toDomain() }

    override suspend fun addBatch(
        medicationId: MedicationId,
        amount: Quantity,
        strengthPerUnit: BigDecimal,
        expiryDate: LocalDate,
        addedAt: Instant,
    ) {
        // StockBatch's own strength invariant, checked before the row exists: a row that breaks it
        // would make every later read of this medicine's stock throw.
        require(strengthPerUnit > BigDecimal.ZERO) { "A stock batch's strength must be greater than zero" }
        dao.insert(
            StockBatchEntity(
                medicationId = medicationId.value,
                remainingValue = amount.value,
                remainingUnit = amount.unit.name,
                strengthPerUnit = strengthPerUnit,
                expiryDate = expiryDate,
                addedAt = addedAt,
            ),
        )
    }

    override suspend fun applyConsumption(updates: List<BatchRemainingUpdate>) {
        dao.applyConsumption(updates.map { StockBatchDao.RemainingUpdate(it.batchId.value, it.remaining) })
    }

    override suspend fun recordDraws(doseId: DoseId, draws: List<BatchDraw>) {
        if (draws.isEmpty()) return
        drawDao.insert(
            draws.map { StockDrawEntity(doseId.value, it.batchId.value, it.amount, it.unit.name) },
        )
    }

    override suspend fun returnDraws(doseId: DoseId): Int {
        // The cascade on stock_batches has already dropped any draw whose batch was removed, so
        // every draw read here still has a batch to go back to.
        val returned = drawDao.drawsFor(doseId.value).count { dao.addToRemaining(it.batchId, it.amountValue) }
        drawDao.deleteFor(doseId.value)
        return returned
    }

    override suspend fun removeBatch(batchId: StockBatchId) {
        dao.delete(batchId.value)
    }
}

internal fun StockBatchEntity.toDomain(): StockBatch = StockBatch(
    id = StockBatchId(id),
    medicationId = MedicationId(medicationId),
    remaining = remainingValue,
    unit = DoseUnit.valueOf(remainingUnit),
    strengthPerUnit = strengthPerUnit,
    expiryDate = expiryDate,
    addedAt = addedAt,
)
