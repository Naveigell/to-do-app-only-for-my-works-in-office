Build a modern cross-platform desktop To-Do app for Windows, macOS, Linux. Use JavaFX with hidden local SQLite storage. Support EN/ID localization, persisted light/dark themes, editable reminder time, startup overdue checks, tray minimization, and native reminder notifications while the app runs.

## Layout
- Left sidebar: branding, Today / Upcoming / Overdue / All Cards filters, language selector, theme toggle, reminder time.
- Header: quick search and new date-card action.
- Main: responsive wrapping grid of date cards.

## Date cards
- One card per date; clicking its header opens an inline date picker and reschedules tasks immediately.
- Card body contains checkable tasks. Each task has its own `NOT_YET_DONE`, `PENDING`, or `DONE` status, edit/delete controls, and inline add-task input.
- Confirm before adding, editing, or deleting a task. Persist every accepted change immediately.
- Drag cards to swap `sort_order`; status belongs to individual tasks, not cards.
- Use clear card surfaces, rounded corners, subtle elevation, accessible control labels, and visible drag targets.

## SQLite
- `task_cards`: `id` primary key, unique ISO `due_date`, integer `sort_order`.
- `task_items`: `id` primary key, `card_id` foreign key with cascade delete, `title`, `is_checked`, task-level `status` constrained to the three supported values.
- `settings`: key/value entries for language, theme, and reminder time (`HH:mm`).
- Keep migrations safe and idempotent; preserve existing user data.

## Reminders and tray
- At launch, alert when a card before today contains a task not marked `DONE`.
- Closing the window hides it to the system tray when supported; tray menu reopens or exits.
- During runtime, notify once per day at the configured local time when today's card has any task not `DONE`. Persist a per-day sent marker to prevent duplicate notifications.
- Explain platform limits honestly; reminders cannot fire when the app is not running unless OS startup scheduling is implemented.

## Localization and themes
- Language changes update all visible strings without restarting. Put all user-facing text in `messages.properties` and `messages_id.properties`.
- Theme selection persists. Theme controls all surfaces, text, cards, separators, and controls; use readable contrast.
