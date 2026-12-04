# Datebook

Cross-platform desktop to-do app (Windows, macOS, Linux) built with JavaFX and local SQLite storage.

![Datebook icon](src/main/resources/icons/app-icon-256.png)

## Features

- One card per date. Click a card's date to reschedule its tasks.
- Per-task status: **Not yet done** (grey), **Pending** (yellow), **Done** (green).
- Sidebar filters: Today, Upcoming, Overdue, All Cards, In one week, Deleted cards.
- Search by task title and filter by date.
- Drag cards to reorder them.
- Confirmation before adding, editing or deleting a task.
- Deleted cards are kept for 30 days and can be restored. They are purged after that.
- At launch, a dialog lists tasks that are not done.
- Daily reminder at a configurable time, sent once per day. Closing the window hides the app to the system tray.
- Export the last 7 days to a `.txt` file.
- English and Indonesian, light and dark theme. Both are saved.

## Requirements

- JDK 21
- Maven 3.9+

## Run

```bash
mvn javafx:run
```

## Test

```bash
mvn test
```

The first run needs network access to download dependencies.

## Data

Stored locally in `~/.todo-app/todos.db` (SQLite). Nothing is sent over the network.

## Limits

- Reminders fire only while the app is running. The app does not register an OS startup task.
- Cards are purged after 30 days only when the app runs.
- Tray and native notifications depend on OS support.

## Vibe coding

This app was built with vibe coding: the features, code, tests and icon were produced by prompting an AI coding assistant (Claude Code) and reviewing the results. The code has had limited manual review. Some tests have not been run, and the UI has not been fully verified. Check the code before relying on it.

## License

[MIT](LICENSE)
