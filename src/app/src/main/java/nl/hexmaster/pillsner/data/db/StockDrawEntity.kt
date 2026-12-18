package nl.hexmaster.pillsner.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import java.math.BigDecimal

/**
 * One row of the `stock_draws` table (`intake-correction`, design D4): how much one taken dose drew
 * from one stock batch, so a correction away from taken can give exactly that back.
 *
 * The amount is in the batch's own unit, whole-pill rounding included, which is why returning it
 * never converts anything. Both references cascade: purging a dose or removing a batch drops its
 * draws, and a draw whose batch is gone simply returns nothing. Device-only bookkeeping, never in a
 * backup.
 */
@Entity(
    tableName = "stock_draws",
    primaryKeys = ["dose_id", "batch_id"],
    foreignKeys = [
        ForeignKey(
            entity = DoseEntity::class,
            parentColumns = ["id"],
            childColumns = ["dose_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = StockBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["batch_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["batch_id"])],
)
data class StockDrawEntity(
    @ColumnInfo(name = "dose_id") val doseId: Long,
    @ColumnInfo(name = "batch_id") val batchId: Long,
    @ColumnInfo(name = "amount_value") val amountValue: BigDecimal,
    @ColumnInfo(name = "amount_unit") val amountUnit: String,
)
