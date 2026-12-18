package nl.hexmaster.pillsner.domain.intake

import java.time.Instant
import kotlinx.coroutines.test.runTest
import nl.hexmaster.pillsner.data.InMemoryDoseRepository
import nl.hexmaster.pillsner.domain.MutableTestClock
import nl.hexmaster.pillsner.domain.model.Dose
import nl.hexmaster.pillsner.domain.model.DoseId
import nl.hexmaster.pillsner.domain.model.Intake
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.domain.model.MedicationId
import nl.hexmaster.pillsner.domain.model.TestFixtures.mg40
import nl.hexmaster.pillsner.domain.scheduling.SchedulingTestSupport.amsterdam
import nl.hexmaster.pillsner.domain.scheduling.SchedulingTestSupport.at
import nl.hexmaster.pillsner.domain.scheduling.SchedulingTestSupport.today
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Spec: intake-correction. A mis-tapped answer, or a dose taken but never confirmed, can be put
 * right afterwards, and "I didn't take it" is a skip rather than a miss.
 */
class CorrectIntakeTest {

    private val now = at(hour = 15)
    private val clock = MutableTestClock(now, amsterdam)
    private val yesterday = today.minusDays(1)

    @Test
    fun `a missed dose corrected with I took it is taken at its scheduled moment`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(listOf(answeredDose(1, scheduled, IntakeOutcome.MISSED, scheduled)))

        correctWith(doses)(DoseId(1), CorrectionChoice.TOOK_IT, IntakeOutcome.MISSED, openedAt = now)

        val intake = doses.get(DoseId(1))?.intake
        assertEquals(IntakeOutcome.TAKEN, intake?.outcome)
        assertEquals(scheduled, intake?.recordedAt)
    }

    @Test
    fun `a taken dose corrected with I didn't take it is skipped, not missed`() = runTest {
        val scheduled = at(date = yesterday, hour = 8)
        val doses = InMemoryDoseRepository(
            listOf(answeredDose(1, scheduled, IntakeOutcome.TAKEN, at(date = yesterday, hour = 8, minute = 12))),
        )

        correctWith(doses)(DoseId(1), CorrectionChoice.DID_NOT_TAKE_IT, IntakeOutcome.TAKEN, openedAt = now)

        assertEquals(IntakeOutcome.SKIPPED, doses.get(DoseId(1))?.intake?.outcome)
    }

    private fun correctWith(doses: InMemoryDoseRepository) = CorrectIntake(
        doseRepository = doses,
        clock = clock,
    )

    /** A dose of a made-up medicine, already answered with [outcome] at [recordedAt]. */
    private fun answeredDose(id: Long, scheduledAt: Instant, outcome: IntakeOutcome, recordedAt: Instant) = Dose(
        id = DoseId(id),
        medicationId = MedicationId(1),
        medicationName = "Fictorin",
        amount = mg40,
        scheduledAt = scheduledAt,
        intake = Intake(outcome, recordedAt),
    )
}
