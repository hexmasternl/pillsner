package nl.hexmaster.pillsner.ui.medicines.history

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import nl.hexmaster.pillsner.domain.model.Dose
import nl.hexmaster.pillsner.domain.model.DoseId
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.domain.model.Quantity

/**
 * How far a taken dose was from its scheduled moment, in whole minutes rounded down
 * (`medicine-usage-history`, "Taken time and difference in the list"; design D3).
 *
 * The screen turns it into words. [OnTime] reads "on time", with no early or late. An [Off]
 * difference reads in minutes when [Off.hours] is 0 ("25 minutes late"), and otherwise in hours and
 * minutes, leaving out the minutes when [Off.minutes] is 0 ("1 hour 30 minutes early", "2 hours
 * late"). Both parts use the locale's plural forms.
 */
sealed interface TimeDifference {

    /** Less than one whole minute either way. */
    data object OnTime : TimeDifference

    /** At least one whole minute early or late. */
    sealed interface Off : TimeDifference {
        /** The whole minutes off schedule, at least 1. */
        val totalMinutes: Long

        /** The whole hours in [totalMinutes]. */
        val hours: Long get() = totalMinutes / MINUTES_PER_HOUR

        /** The minutes left over after [hours], 0 to 59. */
        val minutes: Long get() = totalMinutes % MINUTES_PER_HOUR
    }

    /** Taken before the scheduled moment. */
    data class Early(override val totalMinutes: Long) : Off {
        init {
            require(totalMinutes >= 1) { "Under a minute is on time" }
        }
    }

    /** Taken after the scheduled moment. */
    data class Late(override val totalMinutes: Long) : Off {
        init {
            require(totalMinutes >= 1) { "Under a minute is on time" }
        }
    }

    private companion object {
        const val MINUTES_PER_HOUR = 60L
    }
}

/**
 * The difference between [scheduledAt] and [takenAt], in whole minutes rounded down. Measured
 * between instants, so a daylight-saving change between the two does not add or remove an hour.
 */
fun timeDifference(scheduledAt: Instant, takenAt: Instant): TimeDifference {
    val elapsed = Duration.between(scheduledAt, takenAt)
    val minutes = elapsed.abs().toMinutes()
    return when {
        minutes == 0L -> TimeDifference.OnTime
        elapsed.isNegative -> TimeDifference.Early(minutes)
        else -> TimeDifference.Late(minutes)
    }
}

/**
 * One row of the Recent doses list (`medicine-usage-history`, "Recent doses list").
 *
 * Moments are local to the device time zone, ready for the screen to format in the user's locale.
 *
 * @property outcome the recorded outcome, or null for a dose not answered yet.
 * @property takenAt for a taken dose with an observed taken time, that time to the minute.
 *   Null otherwise, including for a dose corrected to taken, which has no real taken time.
 * @property difference how far [takenAt] was from the scheduled moment. Null exactly when
 *   [takenAt] is.
 * @property isCorrected true when a correction changed the outcome. Every corrected row says so,
 *   and a row corrected to taken shows that instead of a taken time.
 */
data class RecentDoseRow(
    val doseId: DoseId,
    val scheduledAt: LocalDateTime,
    val amount: Quantity,
    val outcome: IntakeOutcome?,
    val takenAt: LocalDateTime?,
    val difference: TimeDifference?,
    val isCorrected: Boolean,
) {
    /**
     * True when tapping the row opens the correction sheet. Every listed dose with an outcome is
     * inside the correction window, so only a dose not answered yet is excluded.
     */
    val isCorrectable: Boolean get() = outcome != null
}

/** [doses] as Recent doses rows, newest first, with their moments in [zone]. */
fun recentDoseRows(doses: List<Dose>, zone: ZoneId): List<RecentDoseRow> =
    doses.sortedByDescending { it.scheduledAt }.map { dose -> recentDoseRow(dose, zone) }

/** [dose] as a Recent doses row, its moments in [zone]. */
internal fun recentDoseRow(dose: Dose, zone: ZoneId): RecentDoseRow {
    val intake = dose.intake
    val observedTakenAt = intake?.takeIf { it.hasObservedTakenTime }?.recordedAt
    return RecentDoseRow(
        doseId = dose.id,
        scheduledAt = LocalDateTime.ofInstant(dose.scheduledAt, zone),
        amount = dose.amount,
        outcome = intake?.outcome,
        takenAt = observedTakenAt?.let { LocalDateTime.ofInstant(it, zone).truncatedTo(ChronoUnit.MINUTES) },
        difference = observedTakenAt?.let { timeDifference(dose.scheduledAt, it) },
        isCorrected = intake?.correctedAt != null,
    )
}
