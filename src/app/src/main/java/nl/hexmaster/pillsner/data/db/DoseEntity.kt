package nl.hexmaster.pillsner.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.time.Instant

/**
 * One row of the `doses` table (design D9).
 *
 * The medication reference is set to null rather than cascaded when a medication row goes, because
 * a dose is the user's record of what they took and must outlive the medicine. The name and amount
 * snapshots are what keep such a row readable on its own.
 */
@Entity(
    tableName = "doses",
    foreignKeys = [
        ForeignKey(
            entity = MedicationEntity::class,
            parentColumns = ["id"],
            childColumns = ["medication_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["medication_id", "scheduled_at"], unique = true),
        Index(value = ["scheduled_at"]),
        Index(value = ["outcome", "scheduled_at"]),
    ],
)
data class DoseEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "medication_id") val medicationId: Long?,
    @ColumnInfo(name = "medication_name") val medicationName: String,
    @ColumnInfo(name = "amount_value") val amountValue: BigDecimal,
    @ColumnInfo(name = "amount_unit") val amountUnit: String,
    @ColumnInfo(name = "scheduled_at") val scheduledAt: Instant,
    /**
     * When this row was first stored, which is never rewritten afterwards.
     *
     * It is what tells a reminder the platform did not deliver from a dose that never had a
     * chance: a dose planned before its own moment had a window in which to remind, and one
     * generated already lapsed did not (design D4).
     *
     * `defaultValue` is for the migration, which backfills every existing row from `scheduled_at`.
     */
    @ColumnInfo(name = "planned_at", defaultValue = "0") val plannedAt: Instant,
    /** TAKEN, SKIPPED or MISSED; null while the dose is pending. */
    val outcome: String? = null,
    @ColumnInfo(name = "recorded_at") val recordedAt: Instant? = null,
    @ColumnInfo(name = "snoozed_until") val snoozedUntil: Instant? = null,
    @ColumnInfo(name = "first_reminded_at") val firstRemindedAt: Instant? = null,
    /** When the reminder for this dose was last posted, or null while it has never been. */
    @ColumnInfo(name = "last_reminded_at") val lastRemindedAt: Instant? = null,
    /** How many times the reminder has been asked again since it was last posted afresh. */
    @ColumnInfo(name = "reminder_count", defaultValue = "0") val reminderCount: Int = 0,
    /**
     * When the outcome was changed by a correction (`intake-correction`), or null for an outcome
     * nobody corrected. Kept on later corrections. Device-only: a backup does not carry it.
     */
    @ColumnInfo(name = "corrected_at") val correctedAt: Instant? = null,
)
