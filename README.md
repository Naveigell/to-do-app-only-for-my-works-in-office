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

## Windows packaging

JDK 21 and Maven are required to build; end users do not need Java. The installer and app icon come from `src/main/resources/icons`.

Run from the project root. `-ExecutionPolicy Bypass` applies to this run only; it does not change the system policy.

```powershell
# Portable app folder: target\installer\dist\TodoApp
powershell.exe -ExecutionPolicy Bypass -File .\scripts\package.ps1

# Installer: target\installer\dist\TodoApp-1.0.0.exe (or -Type msi)
powershell.exe -ExecutionPolicy Bypass -File .\scripts\package.ps1 -Type exe
```

- `exe` and `msi` need [WiX Toolset 3](https://wixtoolset.org/) with its `bin` directory on PATH.
- Remove `target\installer` manually before rebuilding; the script refuses to overwrite it.
- The installer is unsigned, so Windows SmartScreen may warn on first run.

### Publish a GitHub release

1. Build the `.exe` installer as above.
2. On GitHub: **Releases → Draft a new release**, choose or create a tag such as `v1.0.0`.
3. Under **Attach binaries**, upload `target\installer\dist\TodoApp-1.0.0.exe`.
4. Click **Publish release**.

### Uninstall

1. Exit the app from its system tray menu.
2. Open **Settings → Apps**, select **TodoApp**, click **Uninstall**.

Uninstalling keeps your data in `%USERPROFILE%\.todo-app\todos.db`. Delete that folder yourself to remove it.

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
