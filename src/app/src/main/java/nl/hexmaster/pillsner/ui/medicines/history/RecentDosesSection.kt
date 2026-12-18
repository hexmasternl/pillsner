package nl.hexmaster.pillsner.ui.medicines.history

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import nl.hexmaster.pillsner.R
import nl.hexmaster.pillsner.domain.model.DoseId
import nl.hexmaster.pillsner.domain.model.IntakeOutcome
import nl.hexmaster.pillsner.ui.home.IntakeStatusChip
import nl.hexmaster.pillsner.ui.medicines.rememberQuantityFormatter
import nl.hexmaster.pillsner.ui.theme.PillsnerTheme
import nl.hexmaster.pillsner.ui.theme.Sizes
import nl.hexmaster.pillsner.ui.theme.Spacing
import nl.hexmaster.pillsner.ui.theme.tileContainerColor

/** Test tags for the Recent doses section. */
object RecentDosesTestTags {
    const val HEADER = "recent_doses_header"
    const val EMPTY = "recent_doses_empty"
    const val ROW_PREFIX = "recent_doses_row_"
}

/**
 * The last 14 days of one medicine, newest first, whatever period is selected
 * (`medicine-usage-history`, "Recent doses list"; intake-correction design D6).
 *
 * A plain column inside the screen's scroll: the list holds a few dozen rows at most. A row with
 * an outcome opens the correction sheet; a dose not answered yet is listed but does not respond.
 */
@Composable
fun RecentDosesSection(
    rows: List<RecentDoseRow>,
    onDoseSelected: (DoseId) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = tileContainerColor()),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = Spacing.lg),
        ) {
            Column(
                Modifier.padding(horizontal = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.usage_history_recent_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .semantics { heading() }
                        .testTag(RecentDosesTestTags.HEADER),
                )
                Text(
                    text = stringResource(R.string.usage_history_recent_caption),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (rows.isEmpty()) {
                Text(
                    text = stringResource(R.string.usage_history_recent_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = Spacing.lg)
                        .padding(top = Spacing.md)
                        .testTag(RecentDosesTestTags.EMPTY),
                )
            } else {
                rows.forEachIndexed { index, row ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = Spacing.lg),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                    RecentDoseItem(row = row, onDoseSelected = onDoseSelected)
                }
            }
        }
    }
}

/**
 * One dose: when it was due, how much, its outcome as a chip and, for a taken dose, when it was
 * taken and how far off that was. One accessibility node with the whole sentence; a correctable
 * row adds the "Change outcome" action, an unanswered row has no action at all.
 */
@Composable
private fun RecentDoseItem(
    row: RecentDoseRow,
    onDoseSelected: (DoseId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val category = row.category
    val outcomeLabel = stringResource(category.labelRes)
    val scheduled = row.scheduledAt.asDateAndTime()
    val amount = rememberQuantityFormatter().format(row.amount)
    val detail = row.detailText()
    val description = if (detail == null) {
        stringResource(R.string.usage_history_recent_row_description, scheduled, amount, outcomeLabel)
    } else {
        stringResource(R.string.usage_history_recent_row_description_with_detail, scheduled, amount, outcomeLabel, detail)
    }
    val changeOutcome = stringResource(R.string.usage_history_recent_change_outcome)

    val interaction = if (row.isCorrectable) {
        Modifier.clickable(
            onClickLabel = changeOutcome,
            role = Role.Button,
            onClick = { onDoseSelected(row.doseId) },
        )
    } else {
        Modifier
    }

    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.minTouchTarget)
            .then(interaction)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .testTag(RecentDosesTestTags.ROW_PREFIX + row.doseId.value)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                text = scheduled,
                style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = amount,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IntakeStatusChip(status = category.status, label = outcomeLabel)
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (row.isCorrectable) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.iconDefault),
            )
        }
    }
}

/** The breakdown's category for this row's outcome, so the chip matches the legend. */
internal val RecentDoseRow.category: UsageCategory
    get() = when (outcome) {
        IntakeOutcome.TAKEN -> UsageCategory.TAKEN
        IntakeOutcome.SKIPPED -> UsageCategory.SKIPPED
        IntakeOutcome.MISSED -> UsageCategory.MISSED
        null -> UsageCategory.UNANSWERED
    }

/** "Taken at 08:25, 25 minutes late", "Outcome corrected", or null when the row has neither. */
@Composable
private fun RecentDoseRow.detailText(): String? {
    val takenAt = takenAt
    val difference = difference
    return when {
        takenAt != null && difference != null -> stringResource(
            R.string.usage_history_recent_taken_at,
            takenAt.asTime(),
            difference.text(),
        )
        isCorrected -> stringResource(R.string.usage_history_recent_corrected)
        else -> null
    }
}

/**
 * The difference in words (design D3): "on time", "25 minutes late", "2 hours late" or "1 hour 30
 * minutes early". Every count uses its own plural, and zero minutes after whole hours are left out.
 */
@Composable
internal fun TimeDifference.text(): String = when (this) {
    TimeDifference.OnTime -> stringResource(R.string.usage_history_recent_on_time)
    is TimeDifference.Off -> {
        val early = this is TimeDifference.Early
        val hours = hours.toInt()
        val minutes = minutes.toInt()
        when {
            hours == 0 -> pluralStringResource(
                if (early) R.plurals.usage_history_recent_minutes_early else R.plurals.usage_history_recent_minutes_late,
                minutes,
                minutes,
            )
            minutes == 0 -> pluralStringResource(
                if (early) R.plurals.usage_history_recent_hours_early else R.plurals.usage_history_recent_hours_late,
                hours,
                hours,
            )
            else -> stringResource(
                if (early) {
                    R.string.usage_history_recent_hours_minutes_early
                } else {
                    R.string.usage_history_recent_hours_minutes_late
                },
                pluralStringResource(R.plurals.usage_history_recent_hours, hours, hours),
                pluralStringResource(R.plurals.usage_history_timing_minutes, minutes, minutes),
            )
        }
    }
}

/** "16 Dec 2026 at 08:00", in the reader's locale. */
@Composable
internal fun LocalDateTime.asDateAndTime(): String {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    return stringResource(R.string.usage_history_recent_scheduled, format(dateFormat), asTime())
}

/**
 * The time of day in the reader's locale and their 12- or 24-hour setting (design system section
 * 3.3), which `ofLocalizedTime` alone would ignore.
 */
@Composable
private fun LocalDateTime.asTime(): String {
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val timeFormat = remember(locale, is24Hour) { timeOfDayFormatter(locale, is24Hour) }
    return format(timeFormat)
}

/** A time-of-day formatter for [locale], in 24-hour or 12-hour form as the user has set it. */
internal fun timeOfDayFormatter(locale: Locale, is24Hour: Boolean): DateTimeFormatter =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hm"), locale)

@PreviewLightDark
@Preview(name = "Largest font", fontScale = 2f)
@Preview(name = "German, largest font", fontScale = 2f, locale = "de")
@Composable
private fun RecentDosesSectionPreview() {
    PillsnerTheme {
        Surface {
            RecentDosesSection(
                rows = UsageHistoryPreviewData.recentDoses(),
                onDoseSelected = {},
                modifier = Modifier.padding(Spacing.lg),
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun RecentDosesSectionEmptyPreview() {
    PillsnerTheme {
        Surface {
            RecentDosesSection(
                rows = emptyList(),
                onDoseSelected = {},
                modifier = Modifier.padding(Spacing.lg),
            )
        }
    }
}
