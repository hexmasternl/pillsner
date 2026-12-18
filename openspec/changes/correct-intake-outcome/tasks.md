# Tasks

## 1. Failing tests first

- [x] 1.1 Write the failing unit tests that show the reported problem: in a new `CorrectIntakeTest` (`src/app/src/test/.../domain/intake/`), a missed dose corrected with "I took it" ends up taken at its scheduled moment, and a taken dose corrected with "I didn't take it" ends up skipped. Use made-up medicine names. Verify they fail on `development` because no correction path exists (compile failure against a stubbed `CorrectIntake` that does nothing counts).

## 2. Schema: corrected marker and stock draws (room-schema-change skill)

- [x] 2.1 Add `corrected_at` to `DoseEntity` and a `StockDrawEntity`/`StockDrawDao` for `stock_draws(dose_id, batch_id, amount_value, amount_unit)`, primary key `(dose_id, batch_id)`, both foreign keys `ON DELETE CASCADE`, indexed on `batch_id`. Verify `./gradlew :app:kspDebugKotlin` succeeds.
- [x] 2.2 Write `MIGRATION_6_7`, add it to `Migrations.ALL`, bump `PillsnerDatabase.VERSION` to 7 and commit the exported `schemas/.../7.json`. Verify the new `PillsnerDatabaseMigrationTest` case passes: v6 data with taken, skipped and missed doses and stock batches survives, `corrected_at` is null and `stock_draws` is empty.
- [x] 2.3 Add the guarded `DoseDao.correctIntake(id, expected, outcome, recordedAt, correctedAt): Int` (`WHERE id = ? AND outcome = ?`), `StockBatchDao.addToRemaining(batchId, amount)` and the draw queries. Verify with `DoseDaoTest` (a stale expected outcome updates 0 rows) and `StockBatchDaoTest`/a new `StockDrawDaoTest` (removing a batch or purging a dose drops its draws).
- [x] 2.4 Confirm app reset and the history purge leave no orphaned draws, and that the backup export still writes format 1 unchanged. Verify with the existing reset, retention and backup tests plus one assertion each on `stock_draws`, and a backup round-trip case showing a dose corrected to taken comes back with no corrected mark.

## 3. Domain: record draws, correct intakes

- [x] 3.1 Add `correctedAt: Instant?` (default null) to `Intake` and map it through `RoomDoseRepository` and `InMemoryDoseRepository`. Verify the existing unit tests still pass.
- [x] 3.2 Make `consumeFefo`'s result expose what each batch gave (including whole-pill round-up), and make `ConsumeStockOnTaken.deduct` take the dose id and record the draws in the same transaction. Verify with `FefoConsumptionTest` (spanning, exact-fit and whole-pill cases report their draws) and `ConsumeStockOnTakenTest`/`AnswerDoseTest` (a reminder take writes draws, and skip/snooze write none).
- [x] 3.3 Add `DoseRepository.correctIntake` and the draw operations to the domain repository contracts, with KDoc on the compare-and-set behaviour. Verify both repository implementations compile and the in-memory one is covered by `CorrectIntakeTest`.
- [x] 3.4 Implement `CorrectIntake(doseId, choice, expected, openedAt)`. It checks the 14-day local-date window as of `openedAt`, maps the choice (I took it → TAKEN at the scheduled moment; I didn't take it → SKIPPED at now), does the guarded update, returns or deducts stock in one transaction, flags the stock warning after commit for a correction to taken, and returns `Corrected | Unchanged | Changed`. Verify the 1.1 tests now pass, plus new cases:
  - window edges at local midnight and across a DST change
  - a dose that leaves the window between `openedAt` and Save is still corrected
  - not answered yet is refused
  - stale expected → `Changed`
  - same outcome → `Unchanged` and not marked
  - stock returned per draw
  - removed batch and no-draw doses leave stock as-is
  - low-stock warning enqueued
  - missed rule leaves a corrected dose alone
  - no log call at info level or above on the correction path carries the medicine name, the dose amount or a stock amount (same pattern as the existing stock-logging check)
- [x] 3.5 Make `SummariseTimeDeviation` skip doses corrected to taken, and count only those doses in each bucket's dose count. Verify with a new `SummariseTimeDeviationTest`/`SummariseUsageHistoryTest` case: one late take plus one corrected take gives the late take's deviation over one dose, while the outcome counts include both; a bucket whose only dose was corrected to taken is empty.
- [x] 3.6 Wire `CorrectIntake` in `AppContainer` without any reminder, notification or wear side effect. Verify with a `CorrectIntakeTest` case that corrects yesterday's dose both ways with recording fakes for the alarm scheduler, the reminder notifier and the wear publisher, and asserts each records zero interactions.

## 4. UI: Recent doses and the correction sheet (pillsner-ui-build, app-strings)

- [x] 4.1 Add the strings in all six locales through the `app-strings` skill: section title, 14-day caption, empty line, row texts (taken at / on time / early and late in minutes and in hours and minutes as plurals / corrected), the timing chart's reworded empty-bar announcement, the "Change outcome" click label, the sheet title and options ("I took it", "I didn't take it"), "Save" and the "updated in the meantime" message. Verify `./gradlew :app:lintDebug` reports no MissingTranslation/ExtraTranslation.
- [x] 4.2 Extend `MedicineHistoryViewModel`/`MedicineHistoryUiState` with the 14-day recent-doses list (its own `observeHistoryFor` collection, independent of the period) and the correction sheet state (open, choice, save, result), persisting the open sheet's dose id, choice and `openedAt` in `SavedStateHandle`, and a pure time-difference formatter. Verify with `MedicineHistoryViewModelTest` cases: list order and content, the window edges (00:30 on day −13 listed, 20:00 on day −14 not), independence from the period, the formatter at 0, 59, 60 and 90 minutes early and late, Save enabled only on a change, the `Changed` result message, and the sheet restored after process death.
- [x] 4.3 Build the Recent doses section and rows. Each row is one accessibility node with a "Change outcome" action when correctable, and none when not answered yet. Status chips reuse the intake state roles and icons, and there are previews in light, dark and the largest font. Verify with `MedicineHistoryScreenTest` semantics tests (rows, chips, taken time and difference, corrected label, unanswered row not clickable), and update the timing chart's empty-bar description so a bucket whose only dose was corrected to taken does not read as "none taken".
- [x] 4.4 Build the correction `ModalBottomSheet` (`selectableGroup` with two radio rows, preselection rules, Save enabled only on a change, dismiss changes nothing). Verify with `MedicineHistoryScreenTest`: open from a skipped row, save "I took it", the row and the figures update, dismiss leaves the outcome, and a missed dose starts with no choice.
- [x] 4.5 Run `pillsner-ui-review` on `ui/medicines/history/` and fix every finding. Verify the review reports no violations.

## 5. Website

- [x] 5.1 Describe correcting a dose outcome on the website's usage-history/feature page and in the FAQ, in all six locales, through the `website-feature-sync` skill. Verify `hugo --minify --panicOnWarning` passes and every locale has the same structure as English.

## 6. Verification

- [x] 6.1 Run `verify-change`: unit tests, lint and assembly, plus instrumented tests through `emulator-tests` (the migration, DAO, history screen and safety set, since database and stock code changed). Record the result in this file's Verification section. Verify every listed check passes, and report any failure verbatim.

## Verification

- Unit tests: pass. On the last run (test runner, group 4 at de76b00, re-checked at d127ed9) app had 852 tests, wear 37 and shared 7, with 0 failures. Since then only `src/website/` has changed.
- Lint: pass. `./gradlew lint` gives app 0 errors and 105 warnings, wear 0 errors and 1 warning. The 15 new warnings are `MissingQuantity` "many" on the 5 new es/fr/pt plurals, the same as every existing plural in those locales.
- Assemble debug: pass (`./gradlew assembleDebug`, which includes the build permission guard).
- Strings: 22 new keys in all six locales. The old `usage_history_timing_bar_{day,week}_empty` pair was removed from all six, and lint reports no MissingTranslation or ExtraTranslation.
- UI review (`pillsner-ui-review` on `ui/medicines/history/` and `IntakeStatusChip.kt`): one finding was fixed. Times ignored the 12/24-hour setting (§3.3); after the fix the review reports no violations.
- Instrumented tests: pass for this change. They were selective, by task group, on emulator-5554 (Pixel_10_Pro):
  - Groups 1–2: 10 classes and 104 tests, including `PillsnerDatabaseMigrationTest` with `migrate6To7…`.
  - Group 3: 24 classes and 224 tests.
  - Group 4: 14 classes and 108 tests, plus a re-run of `MedicineHistoryScreenTest`, which passed 25 of 25.
- Pre-existing failures, not regressions: 7 of them fail identically on `development` (dc3f436):
  - `ReminderHistoryPurgeTest#aRefreshsOwnNewInsertsCannotBeUsedAsTheFloorForTheSameWakesPurge` (date-dependent).
  - The first test in each of `PillsnerAppNavigationTest`, `DoseDetailNavigationTest`, `DeadDestinationTest`, `MedicineHistoryNavigationTest`, `MedicationDetailsFlowTest` and `MedicationFormFlowTest` ("No compose hierarchies found": the notification-permission dialog covers a fresh install).
- Flaky, not related to this change: `MedicationFormInsetsTest#keyboardOpen_saveSitsRightAboveTheKeyboard` failed once and passed when re-run unchanged.
### Version review of 27 November 2026

| Component | Was | Now | Reason |
|---|---|---|---|
| .NET SDK | 10.0 | 10.0 and 11.0 side by side | .NET 11 is released and repositories that target `net11.0` could not build (change `worker-image-dotnet-11`). 10.0 stays: LTS, the workers' runtime, and `global.json` pins on 10.x. 11.0 comes from Canonical's .NET backports PPA, the only Ubuntu 24.04 source. |
| `dotnet-ef` tool | `10.*` | `11.*` | Matches the newest SDK major. |

- Review fixes (4ee1089, 7d7d3ec): unit tests pass (app 856, wear 37, shared 7), and lint has 0 errors. `MedicineHistoryScreenTest` passes 27 of 27, including both 2x font-scale tests. It was run with an on-device `am instrument`, because something on the host kept restarting adb and cut off the Gradle connected runs.
- Review: app critic round 1 found 2 Majors and 1 Minor, all fixed; round 2 says ship. Wear critic round 1 found 1 Minor, fixed. Play critic: not needed (no Play trigger).
- Room: pass. `VERSION = 7`, `MIGRATION_6_7` is in `Migrations.ALL`, and `schemas/.../7.json` is committed. The migration test passes, and destructive fallback is not used in main code.
- Website: pass. `hugo --minify --panicOnWarning` builds clean, and the tracking.md and faq.md structure is the same in all six locales.
- Not run:
  - Device scenarios: no reminder, alarm, notification, receiver or manifest code changed.
  - Wear contract: `src/shared` is unchanged. The only wear-side change is `DoseSyncPublisher` no longer re-publishing an unchanged list, and the payload is unchanged.
  - The full instrumented suite: left to CI. CI covers `MedicineHistoryNavigationTest`, the route change and `di/AppContainer.kt`, because their local tests can't pass here.
- Manual testing still needed:
  - Open a medicine's Usage history and correct a skipped dose to taken: the row reads "Outcome corrected", the figures update and stock drops by one dose.
  - Correct it back to "I didn't take it": stock returns.
  - With a watch paired, a correction sends nothing to the watch.
  - The website has no screenshot of the Recent doses section yet.
