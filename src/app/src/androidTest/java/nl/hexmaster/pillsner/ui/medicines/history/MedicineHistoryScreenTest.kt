package nl.hexmaster.pillsner.ui.medicines.history

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.text.NumberFormat
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import nl.hexmaster.pillsner.domain.history.SummariseTimeDeviation
import nl.hexmaster.pillsner.domain.history.SummariseUsageHistory
import nl.hexmaster.pillsner.domain.intake.CorrectionChoice
import nl.hexmaster.pillsner.domain.model.Dose
import nl.hexmaster.pillsner.domain.model.DoseId
import nl.hexmaster.pillsner.domain.model.DoseUnit
import nl.hexmaster.pillsner.domain.model.Intake
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.domain.model.MedicationId
import nl.hexmaster.pillsner.domain.model.Quantity
import nl.hexmaster.pillsner.domain.model.UsagePeriod
import nl.hexmaster.pillsner.ui.theme.PillsnerTheme
import nl.hexmaster.pillsner.ui.theme.Sizes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the usage history screen shows for a known record (spec: medicine-usage-history).
 *
 * The figures come from the real summariser over a fixed set of doses and a fixed clock, so the
 * screen is tested against the same arithmetic the app uses rather than against a hand-made state.
 * Percentages and dates are compared against the same formatters the screen uses, so the test says
 * the same thing in every locale the device may be in.
 */
@RunWith(AndroidJUnit4::class)
class MedicineHistoryScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val amsterdam: ZoneId = ZoneId.of("Europe/Amsterdam")

    /** Monday 14 September 2026, lunchtime: a dose due this evening has not happened yet. */
    private val today: LocalDate = LocalDate.of(2026, 9, 14)
    private val clock: Clock =
        Clock.fixed(ZonedDateTime.of(today, LocalTime.NOON, amsterdam).toInstant(), amsterdam)
    private val summarise = SummariseUsageHistory(clock) { DayOfWeek.MONDAY }
    private val summariseTimeDeviation = SummariseTimeDeviation(clock) { DayOfWeek.MONDAY }
    private val mg40 = Quantity.of("40", DoseUnit.MILLIGRAM)

    private val locale: Locale = Locale.getDefault()
    private val percent = NumberFormat.getPercentInstance(locale)
    private val longDate: DateTimeFormatter =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)

    @Test
    fun theScreenShowsTheMedicineTheTitleTheSegmentsAndTheFigures() {
        showScreen(doses = threeTakenOfFourThisWeek())

        composeRule.onNodeWithTag(MedicineHistoryTestTags.TITLE).assertIsDisplayed()
        composeRule.onNodeWithTag(MedicineHistoryTestTags.MEDICINE_NAME).assertIsDisplayed()
        composeRule.onNodeWithText("Metoprolol").assertIsDisplayed()
        composeRule.onNodeWithTag(period(UsagePeriod.WEEK)).assertIsSelected()
        composeRule.onNodeWithTag(period(UsagePeriod.MONTH)).assertIsDisplayed()
        composeRule.onNodeWithTag(period(UsagePeriod.THREE_MONTHS)).assertIsDisplayed()

        // Four scheduled, three taken: 75 %.
        composeRule.onNodeWithText(percent.format(0.75)).assertIsDisplayed()
        composeRule.onNodeWithTag(MedicineHistoryTestTags.SCHEDULED).assertIsDisplayed()
        composeRule.onNodeWithTag(MedicineHistoryTestTags.TAKEN).assertIsDisplayed()
        composeRule.onNodeWithText("Scheduled").assertIsDisplayed()
        // "Taken" five times on purpose: the count above, the legend row for the same category,
        // and the chips of the three taken rows in Recent doses.
        composeRule.onAllNodesWithText("Taken").assertCountEquals(5)
    }

    @Test
    fun choosingThreeMonthsRecomputesTheFiguresAndTheChart() {
        showScreen(doses = threeTakenOfFourThisWeek() + twoTakenLastMonth())

        composeRule.onNodeWithText("By day").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag(period(UsagePeriod.THREE_MONTHS)).performClick()

        composeRule.onNodeWithTag(period(UsagePeriod.THREE_MONTHS)).assertIsSelected()
        composeRule.onNodeWithText("By week").performScrollTo().assertIsDisplayed()
        // Six scheduled, five taken: 83 %.
        composeRule.onNodeWithText(percent.format(5.0 / 6.0)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theEmptyStateAppearsAndWideningThePeriodReplacesItWithTheFigures() {
        showScreen(doses = twoTakenLastMonth())

        composeRule.onNodeWithTag(MedicineHistoryTestTags.EMPTY).assertIsDisplayed()
        composeRule.onNodeWithText("Nothing recorded for this period").assertIsDisplayed()
        composeRule.onAllNodesWithTag(MedicineHistoryTestTags.ADHERENCE).assertCountEquals(0)

        composeRule.onNodeWithTag(period(UsagePeriod.THREE_MONTHS)).performClick()

        composeRule.onAllNodesWithTag(MedicineHistoryTestTags.EMPTY).assertCountEquals(0)
        composeRule.onNodeWithTag(MedicineHistoryTestTags.ADHERENCE).assertIsDisplayed()
    }

    @Test
    fun theRecordsStartNoteAppearsWhenTheMedicineIsYoungerThanThePeriod() {
        val doses = threeTakenOfFourThisWeek()

        showScreen(doses = doses, earliestRecordedAt = doses.minOf { it.scheduledAt })

        composeRule.onNodeWithTag(MedicineHistoryTestTags.RECORDS_START)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun theRecordsStartNoteIsAbsentWhenTheRecordsReachBackFurther() {
        showScreen(
            doses = threeTakenOfFourThisWeek(),
            earliestRecordedAt = at(today.minusMonths(6)),
        )

        composeRule.onAllNodesWithTag(MedicineHistoryTestTags.RECORDS_START).assertCountEquals(0)
    }

    @Test
    fun everyBarNamesItsBucketAndItsCounts() {
        showScreen(doses = threeTakenOfFourThisWeek())

        // Monday 14 September holds one dose, taken.
        composeRule.onNode(hasContentDescription("${today.format(longDate)}, 1 of 1 dose taken"))
            .assertIsDisplayed()
        // Tuesday 8 September, the first day of the window, holds none.
        composeRule.onNode(
            hasContentDescription("${today.minusDays(6).format(longDate)}, no doses scheduled"),
        ).assertIsDisplayed()
    }

    @Test
    fun aWeeklyBarNamesTheWeekItStartsOn() {
        showScreen(doses = threeTakenOfFourThisWeek())

        composeRule.onNodeWithTag(period(UsagePeriod.THREE_MONTHS)).performClick()

        // Thursday, Friday and Saturday all sit in the week that opened on Monday 7 September:
        // two of those three were taken.
        composeRule.onNode(
            hasContentDescription("Week of ${today.minusDays(7).format(longDate)}, 2 of 3 doses taken"),
        ).assertIsDisplayed()
    }

    @Test
    fun theLegendLeavesOutTheCategoriesThePeriodHasNoneOf() {
        showScreen(doses = threeTakenOfFourThisWeek())

        // Three taken and one missed, no skipped and nothing still unanswered.
        composeRule.onNodeWithTag(row(UsageCategory.TAKEN)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(row(UsageCategory.MISSED)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag(row(UsageCategory.SKIPPED)).assertCountEquals(0)
        composeRule.onAllNodesWithTag(row(UsageCategory.UNANSWERED)).assertCountEquals(0)
    }

    @Test
    fun theTimingAccuracyChartShowsTheOverallFigureAndItsCaption() {
        showScreen(doses = mixedTimingThisWeek())

        // (0 + 10 + 6) minutes over three taken doses averages to 5.
        composeRule.onNodeWithTag(MedicineHistoryTestTags.TIMING_CHART_HEADER)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(MedicineHistoryTestTags.TIMING_OVERALL)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("5 minutes").assertIsDisplayed()
        composeRule.onNodeWithText("Lower is better").assertIsDisplayed()
    }

    @Test
    fun theTimingAccuracyChartIsOmittedWhenNothingWasTaken() {
        showScreen(doses = oneSkippedThisWeek())

        // A skipped dose means the period is not empty, but nothing was taken to time.
        composeRule.onNodeWithTag(MedicineHistoryTestTags.ADHERENCE).assertIsDisplayed()
        composeRule.onAllNodesWithTag(MedicineHistoryTestTags.TIMING_CHART_HEADER).assertCountEquals(0)
    }

    @Test
    fun aTimingBarNamesItsBucketTheAverageAndTheDoseCount() {
        showScreen(doses = mixedTimingThisWeek())

        // Tuesday 8 September (today minus 6) holds no taken dose.
        composeRule.onNode(
            hasContentDescription("${today.minusDays(6).format(longDate)}, no dose with a recorded taken time"),
        ).assertIsDisplayed()
        // today minus 3 was taken ten minutes late: one dose backs its average.
        composeRule.onNode(
            hasContentDescription(
                "${today.minusDays(3).format(longDate)}, 10 minutes off schedule on average, over 1 dose",
            ),
        ).assertIsDisplayed()
    }

    @Test
    fun choosingThreeMonthsBucketsTheTimingChartByWeekWhileAMonthStaysDaily() {
        showScreen(doses = mixedTimingThisWeek())

        composeRule.onNodeWithTag(period(UsagePeriod.MONTH)).performClick()
        composeRule.onNodeWithText("Timing accuracy, by day").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag(period(UsagePeriod.THREE_MONTHS)).performClick()
        composeRule.onNodeWithText("Timing accuracy, by week").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun bothChartsShowAValueAxisStatingItsUnit() {
        showScreen(doses = mixedTimingThisWeek())

        // Outcome chart: the busiest day holds one scheduled dose.
        composeRule.onAllNodesWithText("1 dose").onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("0 doses").onFirst().assertIsDisplayed()
        // Timing chart: the busiest bucket averaged ten minutes off schedule.
        composeRule.onNodeWithText("10 minutes").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("0 minutes").onFirst().performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aDayWhoseOnlyDoseWasCorrectedToTakenIsNotAnnouncedAsNoneTaken() {
        showScreen(
            doses = listOf(
                takenWithDeviation(1, at(today.minusDays(3)), deviationMinutes = 10),
                correctedToTaken(2, at(today.minusDays(3)).plusSeconds(HOUR)),
                correctedToTaken(3, at(today.minusDays(2))),
            ),
        )

        // The corrected dose on day -3 does not count: ten minutes over one dose.
        composeRule.onNode(
            hasContentDescription(
                "${today.minusDays(3).format(longDate)}, 10 minutes off schedule on average, over 1 dose",
            ),
        ).assertExists()
        // Day -2's only dose was corrected to taken: it has no taken time, but was not "none taken".
        composeRule.onNode(
            hasContentDescription("${today.minusDays(2).format(longDate)}, no dose with a recorded taken time"),
        ).assertExists()
    }

    // --- Recent doses (intake-correction) ------------------------------------------------

    @Test
    fun recentDosesAreListedNewestFirst() {
        showScreen(doses = threeTakenOfFourThisWeek())

        composeRule.onNodeWithTag(RecentDosesTestTags.HEADER).performScrollTo().assertIsDisplayed()
        // Scrolling to the header stops with it at the bottom edge, so the caption beneath it
        // needs its own scroll.
        composeRule.onNodeWithText("The last 14 days, newest first").performScrollTo().assertIsDisplayed()
        val tops = listOf(4L, 3L, 2L, 1L).map { id ->
            composeRule.onNodeWithTag(recentRow(id)).fetchSemanticsNode().positionInRoot.y
        }
        assertEquals(tops.sorted(), tops)
    }

    @Test
    fun eachRowNamesTheMomentTheAmountAndTheOutcome() {
        showScreen(doses = threeTakenOfFourThisWeek())

        // Dose 3, two days ago at 08:00, was missed.
        composeRule.onNodeWithTag(recentRow(3))
            .performScrollTo()
            .assert(hasContentDescription("${scheduledText(today.minusDays(2))}, 40 mg, Missed"))
            .assertIsDisplayed()
    }

    @Test
    fun aTakenRowShowsWhenItWasTakenAndHowFarOffThatWas() {
        showScreen(
            doses = listOf(
                takenWithDeviation(1, at(today.minusDays(3)), deviationMinutes = 25),
                takenWithDeviation(2, at(today.minusDays(2)), deviationMinutes = 0),
                takenWithDeviation(3, at(today.minusDays(1)).plusSeconds(2 * HOUR), deviationMinutes = -90),
                takenWithDeviation(4, at(today.minusDays(1)).plusSeconds(4 * HOUR), deviationMinutes = 120),
            ),
        )

        composeRule.onNodeWithTag(recentRow(1)).performScrollTo()
            .assert(hasContentDescription("Taken at ${time(8, 25)}, 25 minutes late", substring = true))
        composeRule.onNodeWithTag(recentRow(2)).performScrollTo()
            .assert(hasContentDescription("Taken at ${time(8, 0)}, on time", substring = true))
        composeRule.onNodeWithTag(recentRow(3)).performScrollTo()
            .assert(hasContentDescription("Taken at ${time(8, 30)}, 1 hour 30 minutes early", substring = true))
        composeRule.onNodeWithTag(recentRow(4)).performScrollTo()
            .assert(hasContentDescription("Taken at ${time(14, 0)}, 2 hours late", substring = true))
        // The visible line says the same as the description.
        composeRule.onNodeWithText("Taken at ${time(8, 25)}, 25 minutes late", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun aRowCorrectedToTakenSaysSoInsteadOfATakenTime() {
        showScreen(doses = listOf(correctedToTaken(1, at(today.minusDays(2)))))

        composeRule.onNodeWithTag(recentRow(1))
            .performScrollTo()
            .assert(
                hasContentDescription("${scheduledText(today.minusDays(2))}, 40 mg, Taken, Outcome corrected"),
            )
        composeRule.onAllNodes(hasContentDescription("Taken at", substring = true)).assertCountEquals(0)
    }

    @Test
    fun anAnsweredRowOffersChangeOutcomeAndAnUnansweredRowIsNotClickable() {
        showScreen(
            doses = listOf(
                dose(1, at(today.minusDays(1)), IntakeOutcome.SKIPPED),
                pending(2, at(today)),
            ),
        )

        composeRule.onNodeWithTag(recentRow(1))
            .performScrollTo()
            .assertHasClickAction()
            .assert(hasClickLabel("Change outcome"))
        composeRule.onNodeWithTag(recentRow(2))
            .performScrollTo()
            .assert(hasContentDescription("Not answered yet", substring = true))
            .assertHasNoClickAction()

        composeRule.onNodeWithTag(recentRow(2)).performClick()
        assertEquals(emptyList<DoseId>(), selectedDoses)
        composeRule.onNodeWithTag(recentRow(1)).performClick()
        assertEquals(listOf(DoseId(1)), selectedDoses)
    }

    @Test
    fun withNothingInFourteenDaysTheSectionSaysSo() {
        showScreen(doses = twoTakenLastMonth())

        composeRule.onNodeWithTag(RecentDosesTestTags.EMPTY).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("No doses in the last 14 days.").assertIsDisplayed()
    }

    @Test
    fun theRecentDosesStayTheSameWhenThePeriodChanges() {
        showScreen(doses = threeTakenOfFourThisWeek() + twoTakenLastMonth())

        composeRule.onNodeWithTag(period(UsagePeriod.THREE_MONTHS)).performClick()

        composeRule.onNodeWithTag(recentRow(1)).performScrollTo().assertIsDisplayed()
        // Doses 5 and 6 are 40 and 30 days old: in the period, not in the 14 days.
        composeRule.onAllNodesWithTag(recentRow(5)).assertCountEquals(0)
        composeRule.onAllNodesWithTag(recentRow(6)).assertCountEquals(0)
    }

    // --- Correction sheet (intake-correction) --------------------------------------------

    @Test
    fun correctingASkippedDoseToTakenUpdatesTheRowAndTheFigures() {
        showScreen(
            doses = listOf(
                dose(1, at(today.minusDays(4)), IntakeOutcome.TAKEN),
                dose(2, at(today.minusDays(2)), IntakeOutcome.SKIPPED),
            ),
        )
        composeRule.onNodeWithText(percent.format(0.5)).assertIsDisplayed()

        composeRule.onNodeWithTag(recentRow(2)).performScrollTo().performClick()

        composeRule.onNodeWithTag(CorrectionSheetTestTags.SHEET).assertIsDisplayed()
        composeRule.onNodeWithText("Did you take this dose?").assertIsDisplayed()
        composeRule.onNodeWithTag(option(CorrectionChoice.DID_NOT_TAKE_IT)).assertIsSelected()
        composeRule.onNodeWithTag(option(CorrectionChoice.TOOK_IT)).assertIsNotSelected()
        composeRule.onNodeWithTag(CorrectionSheetTestTags.SAVE).assertIsNotEnabled()

        composeRule.onNodeWithTag(option(CorrectionChoice.TOOK_IT)).performClick()
        composeRule.onNodeWithTag(option(CorrectionChoice.TOOK_IT)).assertIsSelected()
        composeRule.onNodeWithTag(CorrectionSheetTestTags.SAVE).assertIsEnabled().performClick()

        composeRule.onAllNodesWithTag(CorrectionSheetTestTags.SHEET).assertCountEquals(0)
        composeRule.onNodeWithTag(recentRow(2))
            .performScrollTo()
            .assert(
                hasContentDescription("${scheduledText(today.minusDays(2))}, 40 mg, Taken, Outcome corrected"),
            )
        // Two of two taken now, without leaving the screen.
        composeRule.onNodeWithText(percent.format(1.0)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag(row(UsageCategory.SKIPPED)).assertCountEquals(0)
    }

    @Test
    fun dismissingTheSheetLeavesTheOutcome() {
        showScreen(doses = listOf(dose(1, at(today.minusDays(2)), IntakeOutcome.SKIPPED)))

        composeRule.onNodeWithTag(recentRow(1)).performScrollTo().performClick()
        composeRule.onNodeWithTag(option(CorrectionChoice.TOOK_IT)).performClick()
        Espresso.pressBack()

        composeRule.onAllNodesWithTag(CorrectionSheetTestTags.SHEET).assertCountEquals(0)
        composeRule.onNodeWithTag(recentRow(1))
            .performScrollTo()
            .assert(hasContentDescription("${scheduledText(today.minusDays(2))}, 40 mg, Skipped"))
    }

    @Test
    fun aMissedDoseOpensWithNoChoiceAndSaveDisabled() {
        showScreen(doses = listOf(dose(1, at(today.minusDays(2)), IntakeOutcome.MISSED)))

        composeRule.onNodeWithTag(recentRow(1)).performScrollTo().performClick()

        composeRule.onNodeWithTag(option(CorrectionChoice.TOOK_IT)).assertIsNotSelected()
        composeRule.onNodeWithTag(option(CorrectionChoice.DID_NOT_TAKE_IT)).assertIsNotSelected()
        composeRule.onNodeWithTag(CorrectionSheetTestTags.SAVE).assertIsNotEnabled()

        composeRule.onNodeWithTag(option(CorrectionChoice.DID_NOT_TAKE_IT)).performClick()
        composeRule.onNodeWithTag(CorrectionSheetTestTags.SAVE).assertIsEnabled()
    }

    @Test
    fun theUpdatedInTheMeantimeMessageIsShownOnce() {
        showScreen(
            doses = threeTakenOfFourThisWeek(),
            message = MedicineHistoryMessage.DoseUpdatedInTheMeantime,
        )

        composeRule.onNodeWithText("This dose was updated in the meantime.").assertIsDisplayed()
        assertEquals(1, messagesShown)
    }

    // --- Largest font scale (Recent doses and correction accessibility) -----------------

    @Test
    fun recentDoseRowAndCorrectionSheetWrapAtTheLargestFontScale() {
        assertRowsAndSheetWrapAtTheLargestFont(Locale.ENGLISH)
    }

    @Test
    fun recentDoseRowAndCorrectionSheetWrapAtTheLargestFontScaleInGerman() {
        // German runs longest: "Eingenommen um 08:30, 1 Stunde 30 Minuten zu früh".
        assertRowsAndSheetWrapAtTheLargestFont(Locale.GERMAN)
    }

    /**
     * At 2x text, every line of a taken row (with an hour-and-minutes difference) and of a
     * corrected row is on screen whole, neither clipped by its container nor cut off inside its own
     * text box; then the sheet for a missed dose shows its title, both options and Save whole, with
     * Save still at least the primary action height.
     */
    private fun assertRowsAndSheetWrapAtTheLargestFont(locale: Locale) {
        showScreen(
            doses = listOf(
                takenWithDeviation(1, at(today.minusDays(1)).plusSeconds(2 * HOUR), deviationMinutes = -90),
                correctedToTaken(2, at(today.minusDays(2))),
                dose(3, at(today.minusDays(3)), IntakeOutcome.MISSED),
            ),
            largestFontIn = locale,
        )

        // Date line, amount, chip label and the taken-at or corrected line: four texts per row.
        listOf(1L, 2L).forEach { id ->
            val texts = composeRule.onAllNodes(
                hasAnyAncestor(hasTestTag(recentRow(id))) and hasTextValue(),
                useUnmergedTree = true,
            )
            texts.assertCountEquals(4)
            repeat(4) { index -> texts[index].performScrollTo().assertWhole() }
        }

        composeRule.onNodeWithTag(recentRow(3)).performScrollTo().performClick()

        composeRule.onNodeWithTag(CorrectionSheetTestTags.TITLE, useUnmergedTree = true)
            .performScrollTo()
            .assertWhole()
        CorrectionChoice.entries.forEach { choice ->
            composeRule.onNodeWithTag(option(choice)).performScrollTo().assertIsDisplayed()
            composeRule.onNode(
                hasAnyAncestor(hasTestTag(option(choice))) and hasTextValue(),
                useUnmergedTree = true,
            ).assertWhole()
        }
        composeRule.onNodeWithTag(CorrectionSheetTestTags.SAVE)
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(Sizes.primaryActionHeight)
        composeRule.onNode(
            hasAnyAncestor(hasTestTag(CorrectionSheetTestTags.SAVE)) and hasTextValue(),
            useUnmergedTree = true,
        ).assertWhole()
    }

    private fun hasTextValue() = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)

    /**
     * The node is displayed, its visible bounds are its full bounds (no parent clips it) and its
     * text, if any, fits inside its own box (no line cut off at the bottom or the end).
     */
    private fun SemanticsNodeInteraction.assertWhole(): SemanticsNodeInteraction {
        assertIsDisplayed()
        val visible = getBoundsInRoot()
        val full = getUnclippedBoundsInRoot()
        val name = fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString()
            ?: fetchSemanticsNode().config.getOrNull(SemanticsProperties.TestTag)
        assertTrue(
            "\"$name\" is clipped: visible $visible, full $full",
            (full.bottom - visible.bottom) <= CLIP_TOLERANCE &&
                (full.right - visible.right) <= CLIP_TOLERANCE &&
                (visible.top - full.top) <= CLIP_TOLERANCE &&
                (visible.left - full.left) <= CLIP_TOLERANCE,
        )
        val layouts = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        layouts.forEach { layout ->
            // Not hasVisualOverflow: the semantics re-layout sizes the paragraph to the full width
            // constraint, so its width flag fires for any text shorter than the line. Each line's
            // own extent is the honest check.
            assertFalse(
                "\"$name\" is cut off at the bottom: ${layout.multiParagraph.height} > ${layout.size.height}",
                layout.didOverflowHeight,
            )
            repeat(layout.lineCount) { line ->
                assertFalse("\"$name\" line $line is ellipsized", layout.isLineEllipsized(line))
                assertTrue(
                    "\"$name\" line $line ends past its box: ${layout.getLineRight(line)} > ${layout.size.width}",
                    layout.getLineRight(line) <= layout.size.width + CLIP_TOLERANCE_PX,
                )
            }
        }
        return this
    }

    // --- Fixtures -------------------------------------------------------------------------

    /** Four doses this week: three taken, one missed. The first day of the window holds none. */
    private fun threeTakenOfFourThisWeek(): List<Dose> = listOf(
        dose(1, at(today.minusDays(4)), IntakeOutcome.TAKEN),
        dose(2, at(today.minusDays(3)), IntakeOutcome.TAKEN),
        dose(3, at(today.minusDays(2)), IntakeOutcome.MISSED),
        dose(4, at(today), IntakeOutcome.TAKEN),
    )

    /** Two more taken doses, over a month back, outside the week window. */
    private fun twoTakenLastMonth(): List<Dose> = listOf(
        dose(5, at(today.minusDays(40)), IntakeOutcome.TAKEN),
        dose(6, at(today.minusDays(30)), IntakeOutcome.TAKEN),
    )

    /**
     * Three taken doses this week with known deviations - on time, ten minutes late, six minutes
     * early - and one missed dose that contributes no timing data. Overall average: (0 + 10 + 6) /
     * 3, rounded to 5 minutes; the busiest single bucket is the ten-minute one.
     */
    private fun mixedTimingThisWeek(): List<Dose> = listOf(
        takenWithDeviation(1, at(today.minusDays(4)), deviationMinutes = 0),
        takenWithDeviation(2, at(today.minusDays(3)), deviationMinutes = 10),
        dose(3, at(today.minusDays(2)), IntakeOutcome.MISSED),
        takenWithDeviation(4, at(today), deviationMinutes = -6),
    )

    /** One skipped dose this week: the period is not empty, but nothing was taken. */
    private fun oneSkippedThisWeek(): List<Dose> = listOf(
        dose(1, at(today.minusDays(2)), IntakeOutcome.SKIPPED),
    )

    private fun dose(id: Long, at: Instant, outcome: IntakeOutcome) = Dose(
        id = DoseId(id),
        medicationId = MedicationId(1),
        medicationName = "Metoprolol",
        amount = mg40,
        scheduledAt = at,
        intake = Intake(outcome, at),
    )

    /** A taken dose recorded [deviationMinutes] after its scheduled moment; negative is early. */
    private fun takenWithDeviation(id: Long, scheduledAt: Instant, deviationMinutes: Long) = Dose(
        id = DoseId(id),
        medicationId = MedicationId(1),
        medicationName = "Metoprolol",
        amount = mg40,
        scheduledAt = scheduledAt,
        intake = Intake(IntakeOutcome.TAKEN, scheduledAt.plusSeconds(deviationMinutes * 60)),
    )

    /** A dose a correction moved to taken: its recorded moment is the scheduled one. */
    private fun correctedToTaken(id: Long, scheduledAt: Instant) = Dose(
        id = DoseId(id),
        medicationId = MedicationId(1),
        medicationName = "Metoprolol",
        amount = mg40,
        scheduledAt = scheduledAt,
        intake = Intake(IntakeOutcome.TAKEN, scheduledAt, correctedAt = clock.instant()),
    )

    /** A dose that has not been answered yet. */
    private fun pending(id: Long, scheduledAt: Instant) = Dose(
        id = DoseId(id),
        medicationId = MedicationId(1),
        medicationName = "Metoprolol",
        amount = mg40,
        scheduledAt = scheduledAt,
    )

    private fun at(date: LocalDate): Instant =
        ZonedDateTime.of(date, LocalTime.of(8, 0), amsterdam).toInstant()

    private fun period(period: UsagePeriod) = MedicineHistoryTestTags.PERIOD_PREFIX + period.name

    private fun row(category: UsageCategory) = UsageBreakdownTestTags.ROW_PREFIX + category.name

    private fun recentRow(id: Long) = RecentDosesTestTags.ROW_PREFIX + id

    private fun option(choice: CorrectionChoice) = CorrectionSheetTestTags.OPTION_PREFIX + choice.name

    private val mediumDate: DateTimeFormatter =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    /** The same 12- or 24-hour form the device is set to, as the screen uses. */
    private val shortTime: DateTimeFormatter = timeOfDayFormatter(
        locale,
        android.text.format.DateFormat.is24HourFormat(InstrumentationRegistry.getInstrumentation().targetContext),
    )

    private fun time(hour: Int, minute: Int): String = LocalTime.of(hour, minute).format(shortTime)

    /** "12 Sept 2026 at 08:00", as the row formats a dose's scheduled moment. */
    private fun scheduledText(date: LocalDate): String = "${date.format(mediumDate)} at ${time(8, 0)}"

    private fun hasClickLabel(label: String) = SemanticsMatcher("click label is \"$label\"") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

    /** Every row tapped, in order. */
    private val selectedDoses = mutableListOf<DoseId>()

    /**
     * The screen with its period held here, so tapping a segment recomputes the record the same way
     * the view model does: one window per selection, summarised from the stored doses. The recent
     * doses are the same 14 days the view model reads, whatever the period.
     */
    private fun showScreen(
        doses: List<Dose>,
        earliestRecordedAt: Instant? = null,
        message: MedicineHistoryMessage? = null,
        largestFontIn: Locale? = null,
    ) {
        composeRule.setContent {
            if (largestFontIn == null) {
                Screen(initialDoses = doses, earliestRecordedAt = earliestRecordedAt, initialMessage = message)
            } else {
                AtLargestFont(largestFontIn) {
                    Screen(initialDoses = doses, earliestRecordedAt = earliestRecordedAt, initialMessage = message)
                }
            }
        }
    }

    /**
     * [content] in [locale] at twice the normal text size. The density's font scale is set
     * directly, so text grows a full 2x rather than Android 14's damped non-linear curve: the worst
     * case the layout must survive.
     */
    @Composable
    private fun AtLargestFont(locale: Locale, content: @Composable () -> Unit) {
        val context = LocalContext.current
        val configuration = Configuration(LocalConfiguration.current).apply {
            setLocale(locale)
            fontScale = LARGEST_FONT_SCALE
        }
        val localized = remember(locale) { context.createConfigurationContext(configuration) }
        CompositionLocalProvider(
            LocalContext provides localized,
            LocalConfiguration provides configuration,
            LocalResources provides localized.resources,
            LocalDensity provides Density(LocalDensity.current.density, fontScale = LARGEST_FONT_SCALE),
            content = content,
        )
    }

    /** How many times the screen reported its message shown. */
    private var messagesShown = 0

    /**
     * Holds the doses and the sheet the way the view model does: a tap on an answered row opens
     * the sheet with the current outcome preselected (none for missed), Save is enabled only for a
     * change, and saving rewrites the dose as a correction, so the row and the figures re-read.
     */
    @Composable
    private fun Screen(initialDoses: List<Dose>, earliestRecordedAt: Instant?, initialMessage: MedicineHistoryMessage?) {
        var period by remember { mutableStateOf(UsagePeriod.WEEK) }
        var doses by remember { mutableStateOf(initialDoses) }
        var sheet by remember { mutableStateOf<CorrectionSheetUiState?>(null) }
        var message by remember { mutableStateOf(initialMessage) }
        val windowStart = today.minusDays(13).atStartOfDay(amsterdam).toInstant()
        val recent = recentDoseRows(
            doses.filter { it.scheduledAt >= windowStart && it.scheduledAt <= clock.instant() },
            amsterdam,
        )

        PillsnerTheme {
            MedicineHistoryScreen(
                uiState = MedicineHistoryUiState(
                    medicineName = "Metoprolol",
                    period = period,
                    history = summarise(period, doses, earliestRecordedAt),
                    timeDeviation = summariseTimeDeviation(period, doses),
                    isLoading = false,
                    recentDoses = recent,
                    correctionSheet = sheet,
                    message = message,
                ),
                onPeriodSelected = { period = it },
                onDoseSelected = { id ->
                    selectedDoses += id
                    val row = recent.first { it.doseId == id }
                    val outcome = row.outcome
                    if (sheet == null && outcome != null) {
                        sheet = CorrectionSheetUiState(
                            dose = row,
                            expected = outcome,
                            choice = CorrectionChoice.entries.firstOrNull { it.outcome == outcome },
                            isSaving = false,
                            canSave = false,
                        )
                    }
                },
                onCorrectionChoiceSelected = { choice ->
                    sheet = sheet?.let { it.copy(choice = choice, canSave = choice.outcome != it.expected) }
                },
                onCorrectionSaved = {
                    val open = checkNotNull(sheet)
                    val outcome = checkNotNull(open.choice).outcome
                    doses = doses.map { dose ->
                        if (dose.id != open.dose.doseId) return@map dose
                        val recordedAt = if (outcome == IntakeOutcome.TAKEN) dose.scheduledAt else clock.instant()
                        dose.copy(intake = Intake(outcome, recordedAt, correctedAt = clock.instant()))
                    }
                    sheet = null
                },
                onCorrectionDismissed = { sheet = null },
                onMessageShown = {
                    messagesShown++
                    message = null
                },
                onBack = {},
            )
        }
    }

    private companion object {
        const val HOUR = 3_600L
        const val LARGEST_FONT_SCALE = 2f

        /** Half a pixel of rounding between clipped and unclipped bounds is not a clip. */
        val CLIP_TOLERANCE = 0.5.dp

        /** The same rounding allowance for a text line's extent, which is measured in pixels. */
        const val CLIP_TOLERANCE_PX = 1f
    }
}
