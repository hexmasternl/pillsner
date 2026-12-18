package nl.hexmaster.pillsner.domain.intake

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Spec: intake-correction, "No sensitive logging on the correction path". The path may log ids,
 * outcomes and counts, but at info level or above it never logs a medicine's name, a dose amount
 * or a stock amount.
 *
 * Like the reminders and usage history logging checks, this reads the source of every file a
 * correction runs through, so the mistake is caught at review time rather than on a device.
 */
class CorrectionLoggingTest {

    @Test
    fun theCorrectionPath_neverInterpolatesAnythingButIdsOutcomesAndCountsAboveDebugLevel() {
        val offenders = sources().flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> ABOVE_DEBUG.containsMatchIn(line) && INTERPOLATION.containsMatchIn(line) }
                .filterNot { (_, line) -> unsafeInterpolations(line).isEmpty() }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }

        assertEquals(
            "A correction log line at info or above may carry ids, outcomes and counts only",
            emptyList<String>(),
            offenders,
        )
    }

    private fun unsafeInterpolations(line: String): List<String> =
        TEMPLATE.findAll(line).map { it.value }.filterNot { it in SAFE_INTERPOLATIONS }.toList()

    private fun sources(): List<File> = CORRECTION_PATH.map { path ->
        File(path).also { assertTrue("Expected a source at ${it.absolutePath}", it.isFile) }
    }

    private companion object {
        val ABOVE_DEBUG = Regex("""\bLog\.(i|w|e|wtf)\s*\(""")
        val INTERPOLATION = Regex("""\$""")
        val TEMPLATE = Regex("""\$\{[^}]*}|\$[A-Za-z_][A-Za-z0-9_]*""")

        /** Which dose or medicine by number, what the outcome is and how many. Nothing else. */
        val SAFE_INTERPOLATIONS = setOf(
            "\${doseId.value}",
            "\${dose.id.value}",
            "\${medicationId.value}",
            "\$expected",
            "\$outcome",
            "\$result",
            "\$returned",
            "\${draws.size}",
        )

        private const val MAIN = "src/main/java/nl/hexmaster/pillsner"

        /** Every file a correction runs through, from the use case down to the stores. */
        val CORRECTION_PATH = listOf(
            "$MAIN/domain/intake/CorrectIntake.kt",
            "$MAIN/domain/stock/ConsumeStockOnTaken.kt",
            "$MAIN/domain/stock/FefoConsumption.kt",
            "$MAIN/domain/stock/EvaluateStockWarning.kt",
            "$MAIN/data/stock/RoomStockBatchRepository.kt",
            "$MAIN/data/stock/DataStoreStockWarningQueue.kt",
            "$MAIN/data/RoomDoseRepository.kt",
            "$MAIN/data/db/StockBatchDao.kt",
            "$MAIN/data/db/StockDrawDao.kt",
            "$MAIN/data/db/DoseDao.kt",
        )
    }
}
