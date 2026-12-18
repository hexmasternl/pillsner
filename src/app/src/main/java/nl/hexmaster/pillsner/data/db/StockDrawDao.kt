package nl.hexmaster.pillsner.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

/**
 * Reads and writes of what each taken dose drew from stock (`intake-correction`, design D4).
 *
 * Every write here runs inside the caller's transaction: the draws of a take are written with its
 * intake and deduction, and returning them happens with the correction's outcome change.
 */
@Dao
interface StockDrawDao {

    /**
     * Records the draws of one take. A dose draws from a batch at most once per take, and a dose
     * is taken at most once between corrections, so a clash on `(dose_id, batch_id)` is a bug and
     * fails loudly rather than being merged.
     */
    @Insert
    suspend fun insert(draws: List<StockDrawEntity>)

    /**
     * What [doseId] drew, batch by batch. A draw whose batch has since been removed is already
     * gone with it, so everything returned here still has a batch to go back to.
     */
    @Query("SELECT * FROM stock_draws WHERE dose_id = :doseId ORDER BY batch_id ASC")
    suspend fun drawsFor(doseId: Long): List<StockDrawEntity>

    /** Forgets what [doseId] drew, once it has been given back. */
    @Query("DELETE FROM stock_draws WHERE dose_id = :doseId")
    suspend fun deleteFor(doseId: Long)

    /** Every draw, for tests that check nothing is left orphaned. */
    @Query("SELECT COUNT(*) FROM stock_draws")
    suspend fun count(): Int
}
