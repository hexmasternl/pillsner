package nl.hexmaster.pillsner.domain.model

import java.time.Instant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spec: dose-records, "Dose record model", and intake-correction's corrected mark. */
class IntakeTest {

    private val morning = Instant.parse("2026-09-14T06:00:00Z")

    @Test
    fun `an intake recorded from an answer has no corrected moment`() {
        assertNull(Intake(IntakeOutcome.TAKEN, morning.plusSeconds(720)).correctedAt)
    }

    @Test
    fun `a taken dose nobody corrected has an observed taken time`() {
        assertTrue(Intake(IntakeOutcome.TAKEN, morning.plusSeconds(720)).hasObservedTakenTime)
    }

    @Test
    fun `a dose corrected to taken has no observed taken time`() {
        val intake = Intake(IntakeOutcome.TAKEN, morning, correctedAt = morning.plusSeconds(111_600))

        assertFalse(intake.hasObservedTakenTime)
    }

    @Test
    fun `skipped and missed doses have no observed taken time`() {
        assertFalse(Intake(IntakeOutcome.SKIPPED, morning).hasObservedTakenTime)
        assertFalse(Intake(IntakeOutcome.MISSED, morning).hasObservedTakenTime)
    }
}
