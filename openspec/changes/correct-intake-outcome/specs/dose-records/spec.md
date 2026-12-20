# Spec Delta

## MODIFIED Requirements

### Requirement: Dose record model
The domain layer SHALL define a `Dose` with an identifier, an optional medication identifier, a snapshot of the medicine name, a snapshot of the amount as a `Quantity`, the scheduled moment as an instant, an optional `Intake`, an optional snooze-until moment and an optional first-reminded moment. An `Intake` SHALL carry an outcome of taken, skipped or missed, the moment it was recorded, and an optional corrected moment that is set when the outcome was changed by a correction (`intake-correction`). For taken, the recorded moment is when the medicine was actually taken, except for a dose corrected to taken, whose recorded moment is its scheduled moment and is not an observed taken time. A dose without an intake is pending. Domain types MUST NOT depend on Android framework classes.

#### Scenario: Pending dose
- **WHEN** a dose has no intake
- **THEN** it is pending and has no outcome

#### Scenario: Taken dose records the time taken
- **WHEN** a dose scheduled at 08:00 is recorded as taken at 08:12
- **THEN** its intake outcome is taken, its recorded moment is 08:12 and it has no corrected moment

#### Scenario: Skipped is distinct from missed
- **WHEN** one dose is recorded as skipped and another lapses as missed
- **THEN** the two doses have different outcomes and neither is pending

#### Scenario: A dose corrected to taken
- **WHEN** a dose scheduled at 08:00 that lapsed as missed is corrected to taken at 15:00 the next day
- **THEN** its intake outcome is taken, its recorded moment is 08:00 and its corrected moment is 15:00 the next day
