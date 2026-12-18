# wearable-app Specification

## Purpose
TBD - created by archiving change app-wearable-support. Update Purpose after archive.

## Requirements

### Requirement: Wear OS companion app
Pillsner SHALL ship a Wear OS application with the same application id and signing as the phone app, declared as a companion that requires the phone app. It SHALL consist of the agenda screen and the read-only dose details screen reached from it, and MUST NOT offer any action that creates, changes, confirms, snoozes or skips medicines or doses.

#### Scenario: Watch app opens to the list
- **WHEN** the user opens Pillsner on the watch
- **THEN** the agenda of today and tomorrow is shown

#### Scenario: The only other destination is read-only details
- **WHEN** the user taps a dose on the agenda
- **THEN** the details of the medicine behind it are shown, and the watch's back gesture returns to the agenda

#### Scenario: No write actions
- **WHEN** either watch screen is inspected
- **THEN** it contains no button, gesture, field or menu that changes any dose, schedule, stock level or medicine

### Requirement: Entry content
Each list entry SHALL show the medicine name and the dose amount as formatted by the phone, under a time heading giving the scheduled time formatted for the display language in the watch's time zone. A screen reader MUST read each entry as one item containing name, amount and time.

#### Scenario: Entry today
- **WHEN** a dose of 40 mg of "Ibuprofen" is scheduled at 14:00 today
- **THEN** "Ibuprofen" and "40 mg" appear under a "14:00" heading in the "Today" section

#### Scenario: Entry tomorrow
- **WHEN** a dose is scheduled at 02:00 the next day
- **THEN** it appears under a "02:00" heading in the "Tomorrow" section

#### Scenario: Screen reader
- **WHEN** a screen reader focuses an entry
- **THEN** it announces the name, the amount and the time together

### Requirement: Empty state
When no pending dose falls on today or tomorrow, the screen SHALL show the text "No medicines scheduled for today or tomorrow" from a string resource instead of the list.

#### Scenario: Nothing in the window
- **WHEN** the next pending dose is the day after tomorrow
- **THEN** the screen shows "No medicines scheduled for today or tomorrow" and no entries

#### Scenario: No doses at all
- **WHEN** the phone has published an empty list
- **THEN** the screen shows "No medicines scheduled for today or tomorrow"

#### Scenario: Empty state gives way to an entry
- **WHEN** the empty state is shown and the phone publishes a dose due today
- **THEN** the empty state is replaced by that entry

### Requirement: Phone connection footer
When no phone is connected to the watch, the screen SHALL show a footer stating that the phone is not connected, below the list or the empty state. When no data has ever been received and no phone is connected, the footer SHALL instead tell the user to open Pillsner on the phone to sync. The footer MUST disappear when the phone reconnects.

#### Scenario: Phone out of range
- **WHEN** the paired phone is out of Bluetooth range and not on the same network
- **THEN** the screen shows the last received list and the footer "Phone not connected"

#### Scenario: Never synced
- **WHEN** the watch app is opened before any data has arrived and the phone is not connected
- **THEN** the screen shows the empty state and the footer asking to open Pillsner on the phone

#### Scenario: Reconnected
- **WHEN** the phone reconnects
- **THEN** the footer disappears within one minute

### Requirement: Language follows the phone app
The watch SHALL render its text and time formatting in the language published by the phone app. When no data has been received, it SHALL use the watch's system language. All watch strings MUST have English, Dutch, German, French, Spanish and Portuguese translations, and a missing translation MUST fail the build.

#### Scenario: Dutch phone app
- **WHEN** the phone app is set to Dutch and publishes data
- **THEN** the watch headings, empty state, details labels, footer and version line are shown in Dutch and amounts read as published

#### Scenario: New language phone app
- **WHEN** the phone app is set to Portuguese and publishes data
- **THEN** the watch headings, empty state, details labels, footer and version line are shown in Portuguese and amounts read as published

#### Scenario: Language changed on the phone
- **WHEN** the user switches the phone app from Dutch to English and the phone republishes
- **THEN** the watch renders in English on the next update

#### Scenario: Missing translation
- **WHEN** a watch string has no translation for one of the supported languages
- **THEN** the build fails

### Requirement: Wear form factor and accessibility
Both watch screens SHALL be usable on round and square watch screens, support rotary and touch scrolling, respect the watch font size setting without clipping text, and keep the system time visible at the top. The watch activity SHALL enable edge-to-edge explicitly at creation (see `app-theme`, "Every shipped activity enables edge-to-edge") and leave inset and round-screen padding to the Wear Compose scaffolds, so the app looks the same on every supported Wear OS version.

#### Scenario: Round screen
- **WHEN** the app runs on a round watch
- **THEN** no text is cut off by the screen edge and the list scrolls to reveal every entry

#### Scenario: Empty state on a round screen
- **WHEN** the app runs on a small round watch, no dose is pending today or tomorrow, and the phone is connected
- **THEN** every line of "No medicines scheduled for today or tomorrow" lies entirely inside the circle of the display

#### Scenario: Footer on a round screen
- **WHEN** the app runs on a small round watch and the phone is not connected, whether or not data was ever received
- **THEN** every line of the empty state and of the footer lies entirely inside the circle of the display

#### Scenario: Round screen at the largest font
- **WHEN** the watch font size is at its largest on a small round watch and the screen shows the empty state with or without the footer, in any of the supported languages
- **THEN** every line in the upper half of the screen lies entirely inside the circle at rest, and where the text is taller than the screen, every line in the lower half lies inside it once scrolled to the end

#### Scenario: First lines clear the bezel
- **WHEN** the agenda or the details screen opens on a small round watch, scrolled to the top
- **THEN** the first heading or line of text lies entirely inside the circle of the display

#### Scenario: Last entry clears the bezel
- **WHEN** the agenda holds more doses than fit on a small round watch and the user scrolls to the end, at the default or at the largest watch font size
- **THEN** the whole outline of the last dose entry, including its rounded corners, lies inside the circle of the display

#### Scenario: Mark and version clear the bezel
- **WHEN** the agenda is scrolled to its end on a small round watch, with doses or in the empty state, with or without the phone connection footer, at the default or at the largest watch font size, in any of the supported languages
- **THEN** the whole product mark and every line of the version text lie inside the circle of the display

#### Scenario: Large font
- **WHEN** the watch font size is at its largest
- **THEN** every entry's name and amount and every details line remain fully visible, wrapping where needed

#### Scenario: Rotary scrolling
- **WHEN** the user turns the rotary input
- **THEN** the list scrolls

#### Scenario: Edge-to-edge on the watch
- **WHEN** the watch app is started on a watch running a Wear OS version based on Android 15 or later
- **THEN** the activity has enabled edge-to-edge, the system time stays visible at the top and no entry is hidden behind system UI

### Requirement: No sensitive logging on the watch
The watch app MUST NOT log medicine names or amounts at info level or above.

#### Scenario: Log inspection
- **WHEN** the watch module is inspected by lint
- **THEN** no info, warning or error log statement includes a medicine name or amount

### Requirement: Single per-minute update source

The watch screen SHALL derive all of its per-minute-driven updates (the list contents and the phone-connectivity state) from exactly one per-minute timer per screen session. The app MUST NOT run a second, independent per-minute timer to compute connectivity or any other per-tick value.

#### Scenario: One tick, one connectivity check

- **WHEN** the per-minute timer fires once
- **THEN** the phone-connectivity check runs exactly once for that tick, not twice

#### Scenario: One tick, one list recomputation

- **WHEN** the per-minute timer fires once
- **THEN** the upcoming-doses list is recomputed exactly once for that tick, not twice

### Requirement: Today and tomorrow agenda
The watch screen SHALL list every pending dose scheduled for today or tomorrow in the watch's own time zone, under a "Today" heading and a "Tomorrow" heading from string resources, in that order, and within each day grouped under the time the doses are due, times ascending. Doses due at the same time SHALL share one time heading. A day with no pending dose MUST NOT show its heading. Pending doses whose scheduled time has already passed and that have not been answered SHALL be included, before the future ones of that day. Taken, skipped and missed doses MUST NOT be shown. The list SHALL scroll vertically.

#### Scenario: The rest of today and all of tomorrow
- **WHEN** it is 12:00 and pending doses exist at 13:00 and 20:00 today and at 08:00 tomorrow
- **THEN** all three are listed, the first two under "Today" and the last under "Tomorrow"

#### Scenario: Beyond the six hours that used to be the limit
- **WHEN** it is 12:00 and a pending dose is scheduled at 20:00 the same day
- **THEN** the dose is shown

#### Scenario: Doses at the same time
- **WHEN** two medicines are both due at 08:00 tomorrow
- **THEN** they appear as two entries under one "08:00" heading

#### Scenario: Overdue pending dose
- **WHEN** it is 12:00 and a pending unanswered dose from 11:40 exists alongside one at 14:00
- **THEN** the 11:40 dose is listed first under "Today", then the 14:00 dose

#### Scenario: Nothing left today
- **WHEN** every dose of today has been answered and doses remain for tomorrow
- **THEN** only the "Tomorrow" heading and its doses are shown

#### Scenario: Answered dose disappears
- **WHEN** a listed dose is recorded as taken on the phone and the watch receives the update
- **THEN** the dose is no longer listed

#### Scenario: A longer list scrolls
- **WHEN** the two days hold more doses than fit on the screen
- **THEN** the user can reach every one of them by scrolling, by touch and by rotary

### Requirement: Read-only dose details
Tapping a dose on the agenda SHALL open a screen showing, from string-resource labels: the amount of that dose, the time it is due with an indication when it falls on the next day, the medicine's default dose, its schedule, and its remaining stock. The stock line SHALL be shown only for a medicine that records stock. Every value SHALL be the text the phone published, so it reads exactly as it does on the phone. When the phone published no details for the dose, the screen SHALL say there are none rather than showing an empty screen. The screen MUST be read-only: it MUST NOT contain any control that changes the dose, the medicine, its schedule or its stock. The watch's back gesture SHALL return to the agenda.

#### Scenario: Details of a dose
- **WHEN** the user taps a dose of "Ibuprofen" whose medicine has a default dose of 400 mg, a schedule of twice a day and 24 tablets in stock
- **THEN** the screen shows the medicine's name, this dose's amount and time, "400 mg", the schedule line and the stock line

#### Scenario: Medicine without stock
- **WHEN** the medicine behind the tapped dose records no stock
- **THEN** no stock line is shown

#### Scenario: Stock that has run out
- **WHEN** the medicine behind the tapped dose records stock and none of it is left
- **THEN** a stock line is shown reading zero

#### Scenario: A dose whose medicine is gone
- **WHEN** the phone published a dose without medicine details
- **THEN** the screen shows the dose's own amount and time and says there are no details for this medicine

#### Scenario: Nothing can be changed
- **WHEN** the details screen is inspected
- **THEN** it holds no field, button, menu or gesture that writes anything

#### Scenario: Back to the agenda
- **WHEN** the user performs the watch's back gesture on the details screen
- **THEN** the agenda is shown again

#### Scenario: The dose is answered on the phone
- **WHEN** the dose whose details are open is recorded as taken on the phone and the watch receives the update
- **THEN** the watch returns to the agenda rather than showing a dose that is no longer pending

### Requirement: App mark and version on the agenda
The agenda screen SHALL end with one item showing the product mark and, under it, the installed version name of the watch app as "Version" followed by the version name, from a string resource, both horizontally centred. The item SHALL be the last thing on the screen in every state: after the doses or the empty state, and after the phone connection footer when that is shown. The version name MUST come from the build configuration rather than from text written in code. The item MUST NOT be tappable or offer any action, and a screen reader SHALL read the version text and skip the mark. The details screen MUST NOT show the item.

#### Scenario: End of the agenda
- **WHEN** the agenda holds doses and the installed watch build has version name `0.1.0`
- **THEN** the last item on the screen, below the last dose, shows the product mark with "Version 0.1.0" under it, horizontally centred

#### Scenario: Empty state
- **WHEN** no dose is pending today or tomorrow
- **THEN** the mark and the version are shown below "No medicines scheduled for today or tomorrow"

#### Scenario: Below the connection footer
- **WHEN** the phone is not connected
- **THEN** the mark and the version are shown below the phone connection footer

#### Scenario: Version bump is reflected without code changes
- **WHEN** the version name is raised in the build configuration and the watch app is rebuilt
- **THEN** the agenda shows the new version without any change to Kotlin source

#### Scenario: Not an action
- **WHEN** the user taps the mark or the version
- **THEN** nothing happens

#### Scenario: Screen reader
- **WHEN** a screen reader reaches the end of the agenda
- **THEN** it announces the version text once and does not announce the mark separately

#### Scenario: Details screen
- **WHEN** the details of a dose are shown
- **THEN** neither the mark nor the version is shown

### Requirement: Black watch background
Every watch app screen, the window shown before the first frame, the startup screen and any tile the app offers SHALL use a pure black background (`#000000`), as the Wear OS app quality guidelines require (WO-V13, WO-V15). The startup screen SHALL show the launcher icon at 48 × 48 dp centred on black. Cards and buttons MAY use container colours on top of the black. All text SHALL meet WCAG AA contrast against the surface it sits on.

#### Scenario: Agenda on black
- **WHEN** the agenda opens with doses for today or tomorrow, scrolled to the top or to the end
- **THEN** every pixel inside the display that isn't covered by a dose card, text, an icon, the app mark, the scroll indicator or the system time is `#000000`

#### Scenario: Empty and unreachable states on black
- **WHEN** the agenda shows the empty state, with or without the phone connection footer
- **THEN** every pixel inside the display that isn't covered by text, an icon, the app mark, the scroll indicator or the system time is `#000000`

#### Scenario: Dose details on black
- **WHEN** the details screen for a dose opens
- **THEN** every pixel inside the display that isn't covered by text, an icon, the scroll indicator or the system time is `#000000`

#### Scenario: Startup on black
- **WHEN** the watch app is launched from the app list while its process is not running, on a watch running a Wear OS version below API 31 or at API 31 or later
- **THEN** from the moment the system's window-open transition has finished drawing the app's starting window until the agenda appears, the screen shows the launcher icon artwork (green ring, white disc and capsule) at 48 × 48 dp centred on `#000000`, and nothing else; the system's own transition frames (its scrim or the outgoing watch face) are not the app's and are not counted

#### Scenario: Cards stand out on black
- **WHEN** the agenda shows a due dose and an overdue dose
- **THEN** each card's container colour differs from black, and the card's text meets at least 4.5 : 1 contrast against that container colour

#### Scenario: Secondary text on black
- **WHEN** a screen shows secondary text directly on the background, such as the connection footer or the app mark and version
- **THEN** that text meets at least 4.5 : 1 contrast against `#000000`
