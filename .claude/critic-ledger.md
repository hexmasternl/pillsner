# Critic ledger

How the findings of `pillsner-app-critic`, `pillsner-wear-critic`, `pillsner-wear-color-critic`, `pillsner-play-critic` and `pillsner-proposal-critic` turned out. The critics read this before every review to decide how deep to go per area; whoever ran the critic records the outcome here once the author has acted on the findings. It answers one question: is each critic pulling its weight, and where?

## How to record

- Paste the **Ledger rows** from the critic's report into the table below with outcome `open`.
- Update the outcome when the finding is settled:
  - `real`: the finding was right and was fixed, or a test was added for it.
  - `accepted-risk`: the finding was right but deliberately not fixed (say why in the note).
  - `noise`: the finding was wrong, already handled, or withdrawn by the critic.
- A review that produced no findings still gets one row, with ID `-` and outcome `clean`, so the "no real finding in the last five reviews" rule can see it.
- Keep it append-only. Do not rewrite old rows other than their outcome.

## Areas

Use these names in the `Area` column. Add one only when none fits, and add it here too.

| Critic | Areas |
| --- | --- |
| app | `app/reminders` (alarms, notifications, boot and time receivers), `app/intake` (recording outcomes, adherence), `app/schedule` (schedule model and editor), `app/data` (Room, migrations, backup and restore), `app/ui` (screens and theme), `app/strings` |
| wear | `wear/ui`, `wear/strings`, `wear/sync` (src/shared, publisher, listener, repository), `wear/time` (agenda, midnight, time zones, per-minute timer), `wear/quality` (round screens, rotary, fonts, TalkBack) |
| wear-color | `wear/color` (black background for screens, tiles and splash, colour roles, contrast, burn-in) |
| play | `app/play` (phone manifest, permissions, target API, health and Data safety, backup rules), `wear/play` (watch manifest, form factor, Wear target API, distribution, listing), `release` (bundles, signing, workflow) |
| proposal | `proposal` (proposal, design, delta specs and tasks of a change, before apply) |

## Precision

Review periodically (the `pillsner-tech-debt-scout` agent computes it): per critic and per area, real ÷ (real + accepted-risk + noise). An area that stays at zero real findings over many reviews is one the critics should skip; a critic whose precision stays low needs its mandate narrowed.

## Findings

| Date | Critic | Scope | Round | ID | Severity | Area | Outcome | Note |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2026-10-29 | app | edge-to-edge-correction-and-tests | 1 | APP-1 | Major | app/ui | real | Landscape-cutout test checked only centred nodes; now asserts Back and title, proven by mutation |
| 2026-10-29 | app | edge-to-edge-correction-and-tests | 1 | APP-2 | Major | app/ui | real | Large-font tests now assert title and Back against the status bar |
| 2026-10-29 | app | edge-to-edge-correction-and-tests | 1 | APP-3 | Major | app/ui | real | tasks.md 5.x now say per line what ran and what was handed to manual testing |
| 2026-10-29 | app | edge-to-edge-correction-and-tests | 1 | APP-4 | Minor | app/ui | real | Helper waits out insets animations and its KDoc states the limit |
| 2026-11-10 | proposal | fix-watch-agenda-bottom-inset | 2 | SPEC-1 | Major | proposal | real | Watch packaged only en and nl; fixed in the change by D7, tasks 1.6 and 2.0, with a test that pt and de resolve |
| 2026-11-10 | proposal | fix-watch-agenda-bottom-inset | 2 | SPEC-2 | Major | proposal | real | D5 rewritten: assertion kept, last card selected by greatest bottom edge; tasks 1.4 and 2.2 |
| 2026-11-10 | proposal | fix-watch-agenda-bottom-inset | 2 | SPEC-3 | Minor | proposal | real | D6 pins "end" to the last item and names every state; tasks 1.5 and 1.7 |
| 2026-11-10 | wear | fix-watch-agenda-bottom-inset | 2 | WEAR-1 | Major | wear/strings | real | Version line in nl and pt now asserted (`theVersionLineIsReadInDutch`, `…InPortuguese`); the critic's question also proved real: the non-English footer is now read mid-screen in all six languages |
| 2026-11-10 | wear | fix-watch-agenda-bottom-inset | 2 | WEAR-2 | Minor | wear/ui | real | `VersionNameContractTest` guards that MainActivity passes BuildConfig.VERSION_NAME through WearApp to the agenda |
| 2026-11-10 | play | fix-watch-agenda-bottom-inset | 1 | - | - | wear/play | clean | Build diff is locales and BuildConfig only; no manifest, dependency, distribution or disclosure change. Pre-existing unused `wearMinSdk` raised as a question for the next release review |
| 2026-11-18 | proposal | wear-black-background | 1 | SPEC-1 | Blocker | proposal | real | D2 now adds core-splashscreen with a stated reason; task 3.2 checks startup on API 30 and API 37 |
| 2026-11-18 | proposal | wear-black-background | 1 | SPEC-2 | Major | proposal | real | Startup scenario now requires a 48 dp icon centred on black from the first starting-window frame, below and from API 31 |
| 2026-11-18 | proposal | wear-black-background | 1 | SPEC-3 | Major | proposal | real | Background scenarios list every excluded element; D4 and task 3.1 assert the same |
| 2026-11-18 | proposal | wear-black-background | 2 | - | - | proposal | clean | All round 1 findings resolved; question on README vs CONTRIBUTING.md Toolchain table fixed in the artifacts |
| 2026-11-18 | wear | wear-black-background | 1 | - | - | wear/ui | clean | Startup order (splash, then edge-to-edge, then super.onCreate), manifest themes, splash drawable, tokens and the black-background tests all checked; sync, time and strings untouched (light pass); colour left to the wear-color critic |
| 2026-11-18 | play | wear-black-background | 1 | - | - | wear/play | clean | Merged release manifest regenerated: core-splashscreen 1.2.0 adds no permission or component; WO-V13 and WO-V15 confirmed on the current Wear quality page and met by the window theme, Compose palette and splash theme; no tiles. Console: retake Wear screenshots on black (WO-G5) and resubmit the wear: track |
| 2026-11-18 | wear-color | wear-black-background | 1 | WCOL-1 | Minor | wear/color | real | §2.5's claim that every card has a visible label corrected in design-system.md and .html; the missing visible "overdue" text on the card predates the change and needs its own change |
| 2026-12-18 | proposal | correct-intake-outcome | 1 | SPEC-1 | Major | proposal | real | Corrected mark lost on backup import contradicted the delta; exception stated in both deltas with scenarios, task 2.4 round-trip case |
| 2026-12-18 | proposal | correct-intake-outcome | 1 | SPEC-2 | Major | proposal | real | dose-records model said taken moment is observed; MODIFIED delta adds the corrected moment and scheduled-moment rule |
| 2026-12-18 | proposal | correct-intake-outcome | 1 | SPEC-3 | Major | proposal | real | Recent doses "last 14 days" now equals the correction window, with an edge scenario |
| 2026-12-18 | proposal | correct-intake-outcome | 1 | SPEC-4 | Major | proposal | real | Time difference format defined (on time, minutes, hours and minutes, rounded down) per the user's choice |
| 2026-12-18 | proposal | correct-intake-outcome | 1 | SPEC-5 | Minor | proposal | real | Timing chart accessibility MODIFIED to count only doses with a real taken time |
| 2026-12-18 | proposal | correct-intake-outcome | 1 | SPEC-6 | Minor | proposal | real | Watch clause reworded to "no publication triggered"; stock follows at next publication, with a scenario |
| 2026-12-18 | proposal | correct-intake-outcome | 1 | SPEC-7 | Minor | proposal | real | Task 3.6 asserts zero interactions on recording fakes; task 3.4 adds the logging check |
| 2026-12-18 | proposal | correct-intake-outcome | 1 | SPEC-8 | Minor | proposal | real | Window judged at sheet opening (openedAt), per the user's choice, with a scenario and test case |
| 2026-12-18 | proposal | correct-intake-outcome | 2 | - | - | proposal | clean | SPEC-1..8 all resolved in cf53e0a; no new Blocker or Major. Noted for the app critic: dose detail shows a corrected-to-taken dose's scheduled time as "taken at" |
| 2026-12-18 | app | correct-intake-outcome | 1 | APP-1 | Major | app/intake | real | Recent doses window frozen at view-model creation: a row tapped after midnight showed a false "updated in the meantime". Fixed in 4ee1089 (window recomputed at start, midnight, tap and save; NotCorrectable result) |
| 2026-12-18 | app | correct-intake-outcome | 1 | APP-2 | Major | app/ui | real | No largest-font-scale test for Recent doses rows and the correction sheet; 2x tests in en and de added in 7d7d3ec, and they fail against the old fixed chip height |
| 2026-12-18 | app | correct-intake-outcome | 1 | APP-3 | Minor | app/ui | real | Sheet title used headlineSmall instead of headlineMedium (§3.2, §8.12); fixed in 7d7d3ec |
| 2026-12-18 | wear | correct-intake-outcome | 1 | WEAR-1 | Minor | wear/sync | real | The "No watch publication" THEN was half untested (stock of the corrected medicine in the next publication); a coverage test was added in 4ee1089, green without a code change |
| 2026-12-18 | app | correct-intake-outcome | 2 | - | - | app | clean | APP-1..3 resolved, no new Blocker or Major; the MedicineHistoryScreenTest device run was unconfirmed (host adb interrupted) and is left to CI or a re-run. Question on AppContainer's Clock.systemDefaultZone() fixing the zone at process start went to the user as a separate bug triage |
