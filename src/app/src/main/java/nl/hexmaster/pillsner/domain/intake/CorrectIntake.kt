package nl.hexmaster.pillsner.domain.intake

import java.time.Clock
import java.time.Instant
import nl.hexmaster.pillsner.domain.model.DoseId
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.domain.repository.DoseRepository

/** The two plain answers the correction sheet offers (`intake-correction`, design D2). */
enum class CorrectionChoice {
    /** Records taken, at the dose's scheduled moment. */
    TOOK_IT,

    /** Records skipped, never missed: the user has answered, even if late. */
    DID_NOT_TAKE_IT,
}

/** What a correction did. */
sealed interface CorrectionResult {
    /** The outcome changed, and stock followed. */
    data object Corrected : CorrectionResult

    /** The choice matched the current outcome, so nothing was written and the dose is not marked. */
    data object Unchanged : CorrectionResult

    /**
     * Nothing was written: the dose was not the one the user saw (answered or corrected in the
     * meantime), is not answered yet, or is outside the correction window.
     */
    data object Changed : CorrectionResult
}

/**
 * Corrects a recorded dose outcome after the fact (`intake-correction`, design D5).
 *
 * Stub for task 1.1: it changes nothing, so the failing tests in `CorrectIntakeTest` show the
 * missing behaviour. Task 3.4 implements it.
 */
class CorrectIntake(
    private val doseRepository: DoseRepository,
    private val clock: Clock,
) {

    /**
     * Applies [choice] to the dose [doseId], provided its outcome is still [expected] and it was
     * correctable when the sheet was opened at [openedAt].
     */
    @Suppress("UNUSED_PARAMETER")
    suspend operator fun invoke(
        doseId: DoseId,
        choice: CorrectionChoice,
        expected: IntakeOutcome,
        openedAt: Instant,
    ): CorrectionResult = CorrectionResult.Unchanged
}
