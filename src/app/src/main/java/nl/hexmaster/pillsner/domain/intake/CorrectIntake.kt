package nl.hexmaster.pillsner.domain.intake

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import nl.hexmaster.pillsner.domain.model.Dose
import nl.hexmaster.pillsner.domain.model.DoseId
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.domain.repository.DoseRepository
import nl.hexmaster.pillsner.domain.repository.StockBatchRepository
import nl.hexmaster.pillsner.domain.repository.TransactionRunner
import nl.hexmaster.pillsner.domain.stock.ConsumeStockOnTaken
import nl.hexmaster.pillsner.domain.stock.TakenStockEffect

/**
 * The two plain answers the correction sheet offers (`intake-correction`, design D2).
 *
 * @property outcome what the answer records.
 */
enum class CorrectionChoice(val outcome: IntakeOutcome) {
    /** Records taken, at the dose's scheduled moment. */
    TOOK_IT(IntakeOutcome.TAKEN),

    /** Records skipped, never missed: the user has answered, even if late. */
    DID_NOT_TAKE_IT(IntakeOutcome.SKIPPED),
}

/** What a correction did. */
sealed interface CorrectionResult {
    /** The outcome changed, and stock followed. */
    data object Corrected : CorrectionResult

    /** The choice matched the current outcome, so nothing was written and the dose is not marked. */
    data object Unchanged : CorrectionResult

    /**
     * Nothing was written: the dose was not the one the user saw (answered or corrected in the
     * meantime), is gone, or is not answered yet. This is the one result the user is told about as
     * "updated in the meantime".
     */
    data object Changed : CorrectionResult

    /**
     * Nothing was written: the dose is still what the user saw, but it was outside the correction
     * window when the sheet was opened, or the sheet was opened later than the device clock now
     * reads. Nobody else changed it, so it is not reported as [Changed].
     */
    data object NotCorrectable : CorrectionResult
}

/**
 * The 14 days in which a recorded dose can be corrected (`intake-correction`, "Which doses can be
 * corrected"). Shared by the use case and the Recent doses list, so every answered dose the list
 * shows can be corrected.
 */
object CorrectionWindow {

    /** How many local days the window spans, today included. */
    const val DAYS: Long = 14

    /**
     * The first moment of the window as seen at [at]: the start of the local day 13 days before
     * [at]'s local date in [zone]. Counted in calendar days, not in blocks of 24 hours, so a
     * daylight-saving change inside the window neither adds nor loses an hour at its start. If
     * that midnight falls in a DST gap, the window starts at the first valid moment of that day.
     */
    fun startAt(at: Instant, zone: ZoneId): Instant =
        at.atZone(zone).toLocalDate().minusDays(DAYS - 1).atStartOfDay(zone).toInstant()

    /** True when [scheduledAt] lies in `[startAt(at, zone), at]`, both ends included. */
    fun contains(scheduledAt: Instant, at: Instant, zone: ZoneId): Boolean =
        !scheduledAt.isBefore(startAt(at, zone)) && !scheduledAt.isAfter(at)
}

/**
 * Corrects a recorded dose outcome after the fact (`intake-correction`, design D5).
 *
 * This is kept separate from [AnswerDose] on purpose. "The first answer wins" stays the rule for
 * reminders and the watch. A correction only ever touches a dose that already has an outcome, so it
 * never competes with a reminder answer or the missed check for the same row. It has no reminder,
 * notification or watch side effect either, because a dose with an outcome has none of those.
 *
 * @param stockBatchRepository where a correction away from taken gives back what the dose drew.
 * @param consumeStockOnTaken what a correction to taken does to stock, exactly as for a reminder
 *   take.
 * @param transactionRunner makes the outcome change and its stock effect one unit.
 * @param clock gives "now", used for the skipped moment and the corrected mark, and the device
 *   time zone that the window is judged in.
 */
class CorrectIntake(
    private val doseRepository: DoseRepository,
    private val stockBatchRepository: StockBatchRepository,
    private val consumeStockOnTaken: ConsumeStockOnTaken,
    private val transactionRunner: TransactionRunner,
    private val clock: Clock,
) {

    /**
     * Applies [choice] to the dose [doseId], provided its outcome is still [expected] and it was
     * correctable when the sheet was opened at [openedAt].
     *
     * The window is judged at [openedAt] in the clock's zone, so a dose that leaves the window at
     * midnight while the sheet is open is still corrected. A dose outside the window, or an
     * [openedAt] later than the clock, is refused with [CorrectionResult.NotCorrectable]. "I took
     * it" records taken at the scheduled moment.
     * "I didn't take it" records skipped at the current moment. Stock and the corrected mark change
     * in the same transaction. After a correction to taken, the stock warning is evaluated once that
     * transaction has committed.
     */
    suspend operator fun invoke(
        doseId: DoseId,
        choice: CorrectionChoice,
        expected: IntakeOutcome,
        openedAt: Instant,
    ): CorrectionResult {
        var stockEffect: TakenStockEffect? = null
        val result = transactionRunner.inTransaction {
            val now = clock.instant()
            val dose = doseRepository.get(doseId)
            val outcome = choice.outcome
            when {
                dose == null || dose.intake?.outcome != expected -> CorrectionResult.Changed
                !isCorrectable(dose, openedAt, now) -> CorrectionResult.NotCorrectable
                outcome == expected -> CorrectionResult.Unchanged
                else -> {
                    val recordedAt = if (outcome == IntakeOutcome.TAKEN) dose.scheduledAt else now
                    if (doseRepository.correctIntake(doseId, expected, outcome, recordedAt, correctedAt = now)) {
                        stockEffect = adjustStock(dose, from = expected, to = outcome)
                        CorrectionResult.Corrected
                    } else {
                        CorrectionResult.Changed
                    }
                }
            }
        }
        stockEffect?.let { consumeStockOnTaken.flagWarning(it) }
        return result
    }

    private fun isCorrectable(dose: Dose, openedAt: Instant, now: Instant): Boolean =
        !openedAt.isAfter(now) && CorrectionWindow.contains(dose.scheduledAt, openedAt, clock.zone)

    /**
     * Gives back what a taken dose drew, or draws for a dose that is now taken. Missed to skipped
     * does neither.
     */
    private suspend fun adjustStock(dose: Dose, from: IntakeOutcome, to: IntakeOutcome): TakenStockEffect? {
        if (from == IntakeOutcome.TAKEN) stockBatchRepository.returnDraws(dose.id)
        if (to != IntakeOutcome.TAKEN) return null
        return consumeStockOnTaken.deduct(dose.id, dose.medicationId, dose.amount)
    }
}
