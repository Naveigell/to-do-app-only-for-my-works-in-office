package com.example.todo;

import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

public class TodoApplication extends Application {
    private final TodoRepository repository = new TodoRepository();
    private final FlowPane cards = new FlowPane(16, 16);
    private ResourceBundle text;
    private ComboBox<String> language;
    private TextField search;
    private DatePicker dateFilter;
    private TextField reminderTime;
    private CheckBox reminderEnabled;
    private Button reminderSave;
    private BorderPane root;
    private Scene scene;
    private String filter = "ALL";
    private static final int[] ICON_SIZES = {16, 24, 32, 48, 64, 128, 256, 512};
    private java.awt.TrayIcon trayIcon;
    private Button newCardButton, applySearchButton, clearSearchButton, exportButton;
    private ComboBox<String> themeSelector;
    private Label languageLabel, themeLabel, reminderLabel;
    private final java.util.Map<String, Button> navigation = new java.util.HashMap<>();

    /** Build the window and start the tray and reminder services. */
    @Override public void start(Stage stage) {
        boolean dark = repository.setting("theme", "light").equals("dark");
        Application.setUserAgentStylesheet(
                dark
                        ? new PrimerDark().getUserAgentStylesheet()
                        : new PrimerLight().getUserAgentStylesheet());
        language = new ComboBox<>(FXCollections.observableArrayList("English", "Bahasa Indonesia"));
        language.getSelectionModel().select(repository.setting("language", "en").equals("id") ? 1 : 0);
        loadText();
        language.setOnAction(e -> {
            try {
                repository.setSetting(
                        "language",
                        language.getSelectionModel().getSelectedIndex() == 1 ? "id" : "en");
            } catch (SQLException ex) {
                error(ex);
            }
            loadText();
            refresh();
        });
        search = new TextField();
        applySearchButton = new Button();
        applySearchButton.setOnAction(e -> refresh());
        clearSearchButton = new Button();
        clearSearchButton.setOnAction(e -> {
            search.clear();
            dateFilter.setValue(null);
            refresh();
        });
        HBox searchRow = new HBox(8, search, applySearchButton, clearSearchButton);
        HBox.setHgrow(search, Priority.ALWAYS);
        dateFilter = new DatePicker();
        dateFilter.setPromptText(tr("filter_date"));
        dateFilter.setMaxWidth(Double.MAX_VALUE);
        dateFilter.valueProperty().addListener((o, a, b) -> refresh());
        newCardButton = new Button();
        newCardButton.setOnAction(e -> createCard());
        exportButton = new Button();
        exportButton.setOnAction(e -> exportCsv());
        search.setMaxWidth(Double.MAX_VALUE);
        VBox top = new VBox(12, new Label("DATEBOOK"), searchRow, dateFilter, newCardButton);
        newCardButton.setMaxWidth(Double.MAX_VALUE);
        newCardButton.setAlignment(Pos.CENTER_LEFT);
        themeSelector = new ComboBox<>(FXCollections.observableArrayList(tr("light"), tr("dark")));
        themeSelector.getSelectionModel().select(dark ? 1 : 0);
        themeSelector.setMaxWidth(Double.MAX_VALUE);
        themeSelector.setOnAction(e -> {
            boolean enabled = themeSelector.getSelectionModel().getSelectedIndex() == 1;
            try {
                repository.setSetting("theme", enabled ? "dark" : "light");
            } catch (SQLException ex) {
                error(ex);
            }
            Application.setUserAgentStylesheet(
                    enabled
                            ? new PrimerDark().getUserAgentStylesheet()
                            : new PrimerLight().getUserAgentStylesheet());
            applyTheme();
            refresh();
        });
        VBox sidebar = new VBox(
                10,
                brand(),
                navButton("today", "TODAY"),
                navButton("upcoming", "UPCOMING"),
                navButton("overdue", "OVERDUE"),
                navButton("all_cards", "ALL"),
                navButton("deleted_cards", "DELETED"),
                navButton("in_one_week", "IN_ONE_WEEK"),
                new Separator(),
                languageLabel = new Label(),
                language,
                themeLabel = new Label(),
                themeSelector,
                new Separator(),
                reminderLabel = new Label(),
                reminderControl(),
                exportButton);
        sidebar.setPadding(new Insets(20));
        sidebar.setPrefWidth(210);
        ScrollPane sidebarScroll = new ScrollPane(sidebar);
        sidebarScroll.setFitToWidth(true);
        sidebarScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sidebarScroll.setPrefViewportWidth(210);
        cards.setPadding(new Insets(8));
        cards.setPrefWidth(960);
        cards.setMaxWidth(Double.MAX_VALUE);
        ScrollPane scroll = new ScrollPane(cards);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
        VBox main = new VBox(18, top, scroll);
        main.setPadding(new Insets(28));
        VBox.setVgrow(scroll, Priority.ALWAYS);
        root = new BorderPane(main);
        root.setLeft(sidebarScroll);
        Label clock = new Label();
        clock.setStyle("-fx-font-size: 28px; -fx-font-weight: bold;");
        clock.setWrapText(true);
        clock.setPadding(new Insets(18, 28, 18, 28));
        Runnable updateClock = () -> {
            Locale locale = language.getSelectionModel().getSelectedIndex() == 1
                    ? Locale.forLanguageTag("id") : Locale.ENGLISH;
            clock.setText(java.time.ZonedDateTime.now().format(
                    DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy  HH:mm:ss", locale)));
        };
        updateClock.run();
        Timeline clockTimer = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), e -> updateClock.run()));
        clockTimer.setCycleCount(Timeline.INDEFINITE);
        clockTimer.play();
        root.setTop(clock);
        loadText();
        refresh();
        applyTheme();
        scene = new Scene(root, 1440, 900);
        stage.setTitle("Datebook");
        for (int n : ICON_SIZES) {
            var in = TodoApplication.class.getResourceAsStream("/icons/app-icon-" + n + ".png");
            if (in != null) {
                stage.getIcons().add(new javafx.scene.image.Image(in));
            }
        }
        stage.setScene(scene);
        stage.setMaximized(true);
        stage.show();
        Platform.runLater(this::showUnfinished);
        // Without this JavaFX exits as soon as the window is hidden, which killed the reminder timer.
        Platform.setImplicitExit(false);
        stage.setOnCloseRequest(e -> {
            if (java.awt.SystemTray.isSupported() && trayIcon != null) {
                e.consume();
                stage.hide();
            } else {
                // No tray to reopen from, so closing the window must quit the app.
                Platform.exit();
            }
        });
        installTray(stage);
        startReminder();
    }

    /** Show unfinished tasks at startup. */
    private void showUnfinished() {
        showTasks(null, "unfinished_title", "unfinished_header");
    }

    /** Topmost modal listing unfinished tasks; only that date when given. */
    private void showTasks(LocalDate only, String titleKey, String headerKey) {
        VBox list = new VBox(6);
        for (DateCard c : repository.cards()) {
            if (only != null && !c.dueDate().equals(only)) {
                continue;
            }
            for (TaskItem t : c.tasks()) {
                if (t.status().equals("DONE")) {
                    continue;
                }
                boolean p = t.status().equals("PENDING");
                Label s = new Label(statusLabel(t.status()));
                s.setStyle(
                        "-fx-background-color:" + (p ? "#fde68a" : "#d1d5db")
                                + ";-fx-text-fill:#111827;-fx-background-radius:6;-fx-padding:2 8;");
                Label title = new Label("- " + c.dueDate() + "  ·  " + t.title());
                title.setWrapText(true);
                HBox row = new HBox(10, s, title);
                row.setAlignment(Pos.CENTER_LEFT);
                list.getChildren().add(row);
            }
        }
        if (list.getChildren().isEmpty()) {
            return;
        }
        ScrollPane sp = new ScrollPane(list);
        sp.setFitToWidth(true);
        sp.setPrefViewportHeight(300);
        sp.setPrefViewportWidth(520);
        Dialog<Void> d = new Dialog<>();
        d.setTitle(tr(titleKey));
        d.setHeaderText(tr(headerKey));
        d.getDialogPane().setContent(sp);
        d.getDialogPane().getButtonTypes().add(ButtonType.OK);
        d.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        ((Stage) d.getDialogPane().getScene().getWindow()).setAlwaysOnTop(true);
        d.show();
    }

    /** Look up a localized message. */
    private String tr(String key) {
        return text.getString(key);
    }

    /** Load the selected language bundle. */
    private void loadText() {
        text = ResourceBundle.getBundle(
                "messages",
                language.getSelectionModel().getSelectedIndex() == 1
                        ? Locale.forLanguageTag("id")
                        : Locale.ENGLISH);
    }

    /** Create the sidebar branding. */
    private Label brand() {
        Label b = new Label("◷  Datebook");
        b.setStyle("-fx-font-size:20px;-fx-font-weight:bold;-fx-padding:0 0 20 0;");
        return b;
    }

    /** Create and register a sidebar filter. */
    private Button navButton(String key, String mode) {
        Button b = new Button();
        b.setMaxWidth(Double.MAX_VALUE);
        b.setAlignment(Pos.CENTER_LEFT);
        b.setUserData(key);
        navigation.put(mode, b);
        b.setOnAction(e -> {
            filter = mode;
            refresh();
        });
        return b;
    }

    /** Create the reminder time control. */
    private javafx.scene.Node reminderControl() {
        reminderTime = new TextField(repository.setting("reminder_time", "18:00"));
        reminderTime.setPromptText("HH:mm");
        reminderEnabled = new CheckBox();
        reminderEnabled.setSelected(Boolean.parseBoolean(repository.setting("reminder_enabled", "true")));
        reminderEnabled.setOnAction(e -> {
            try {
                repository.setSetting("reminder_enabled", Boolean.toString(reminderEnabled.isSelected()));
                if (reminderEnabled.isSelected()) checkReminder();
            } catch (SQLException ex) {
                reminderEnabled.setSelected(!reminderEnabled.isSelected());
                error(ex);
            }
        });
        Button save = reminderSave = new Button(tr("save"));
        Label saved = new Label();
        javafx.animation.PauseTransition hideSaved = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(2));
        hideSaved.setOnFinished(e -> saved.setText(""));
        save.setOnAction(e -> {
            try {
                LocalTime value = LocalTime.parse(reminderTime.getText().trim());
                repository.setSetting("reminder_time", value.toString());
                reminderTime.setText(value.toString());
                // Visible confirmation that the time was stored; clears itself after 2 seconds.
                saved.setText("✓ " + tr("reminder_saved"));
                hideSaved.playFromStart();
                checkReminder();
            } catch (Exception ex) {
                error(new IllegalArgumentException(tr("invalid_time")));
            }
        });
        HBox controls = new HBox(8, reminderTime, save);
        controls.setAlignment(Pos.CENTER_LEFT);
        reminderTime.setPrefWidth(90);
        reminderTime.setMinWidth(0);
        save.setMinWidth(Region.USE_PREF_SIZE);
        HBox.setHgrow(reminderTime, Priority.ALWAYS);
        return new VBox(6, reminderEnabled, controls, saved);
    }

    /** Export recent tasks as a text file. */
    private void exportCsv() {
        if (!confirm(tr("export_confirm"))) {
            return;
        }
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle(tr("export_csv"));
        chooser.setInitialFileName("datebook.txt");
        chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("Text files", "*.txt"));
        java.io.File file = chooser.showSaveDialog(scene.getWindow());
        if (file == null) {
            return;
        }
        Locale loc = language.getSelectionModel().getSelectedIndex() == 1
                ? Locale.forLanguageTag("id")
                : Locale.ENGLISH;
        LocalDate today = LocalDate.now(), from = today.minusDays(7);
        StringBuilder sb = new StringBuilder();
        repository.cards().stream()
                .filter(c -> !c.dueDate().isBefore(from)
                        && !c.dueDate().isAfter(today)
                        && !c.tasks().isEmpty())
                .sorted(java.util.Comparator.comparing(DateCard::dueDate).reversed())
                .forEach(c -> {
                    sb.append(c.dueDate().format(DateTimeFormatter.ofPattern("d MMMM yyyy", loc)).toLowerCase(loc))
                            .append("\n");
                    for (TaskItem t : c.tasks()) {
                        sb.append("- ")
                                .append(t.title())
                                .append(" (")
                                .append(t.status().toLowerCase(Locale.ROOT).replace('_', ' '))
                                .append(")\n");
                    }
                    sb.append("\n");
                });
        try {
            java.nio.file.Files.writeString(file.toPath(), sb.toString().stripTrailing() + "\n");
        } catch (Exception ex) {
            error(ex);
        }
    }

    /** Create a date card or offer to restore one. */
    private void createCard() {
        DatePicker picker = new DatePicker(LocalDate.now());
        Dialog<LocalDate> d = new Dialog<>();
        d.setTitle(tr("new_card"));
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        d.getDialogPane().setContent(picker);
        d.setResultConverter(b -> b == ButtonType.OK ? picker.getValue() : null);
        d.showAndWait().ifPresent(date -> {
            try {
                long deletedId = repository.deletedCardId(date);
                if (deletedId >= 0) {
                    if (confirm(tr("confirm_restore_date"))) {
                        repository.restoreCard(deletedId);
                    }
                } else {
                    repository.addCard(date);
                }
                refresh();
            } catch (SQLException e) {
                error(e);
            }
        });
    }

    /** Refresh the controls and filtered card grid. */
    private void refresh() {
        if (root == null) {
            return;
        }
        boolean dark = repository.setting("theme", "light").equals("dark");
        for (var item : navigation.entrySet()) {
            Button b = item.getValue();
            b.setText(tr(b.getUserData().toString()));
            boolean active = item.getKey().equals(filter);
            b.setStyle(
                    active
                            ? (dark
                                    ? "-fx-background-color:#34425d;-fx-text-fill:#ffffff;-fx-font-weight:bold;"
                                    : "-fx-background-color:#dce8ff;-fx-text-fill:#2457b2;-fx-font-weight:bold;")
                            : (dark
                                    ? "-fx-background-color:transparent;-fx-text-fill:#e5e7eb;"
                                    : "-fx-background-color:transparent;-fx-text-fill:#334155;"));
        }
        languageLabel.setText(tr("language"));
        themeLabel.setText(tr("theme"));
        themeSelector.getSelectionModel().select(repository.setting("theme", "light").equals("dark") ? 1 : 0);
        reminderLabel.setText(tr("reminder_time"));
        reminderEnabled.setText(tr("reminder_enabled"));
        reminderSave.setText(tr("save"));
        exportButton.setText(tr("export_csv"));
        search.setPromptText(tr("search"));
        applySearchButton.setText(tr("search_apply"));
        clearSearchButton.setText(tr("search_clear"));
        dateFilter.setPromptText(tr("filter_date"));
        newCardButton.setText(tr("new_card"));
        cards.getChildren().clear();
        if (filter.equals("DELETED")) {
            showDeleted();
            return;
        }
        String q = search.getText().trim().toLowerCase(Locale.ROOT);
        LocalDate today = LocalDate.now();
        for (DateCard c : repository.cards()) {
            if (dateFilter.getValue() != null && !c.dueDate().equals(dateFilter.getValue())) {
                continue;
            }
            if (filter.equals("TODAY") && !c.dueDate().equals(today)
                    || filter.equals("IN_ONE_WEEK")
                            && (c.dueDate().isBefore(today.minusDays(7)) || c.dueDate().isAfter(today))
                    || filter.equals("UPCOMING") && !c.dueDate().isAfter(today)
                    || filter.equals("OVERDUE")
                            && (!c.dueDate().isBefore(today)
                                    || c.tasks().stream().allMatch(t -> t.status().equals("DONE")))) {
                continue;
            }
            if (!q.isEmpty()
                    && !c.tasks().stream().anyMatch(t -> normalizeSearch(t.title()).contains(normalizeSearch(q)))) {
                continue;
            }
            cards.getChildren().add(cardView(c));
        }
    }

    /** Build an interactive card and its task controls. */
    private VBox cardView(DateCard card) {
        Label date = new Label(dateLabel(card.dueDate()));
        boolean incomplete = card.tasks().stream().anyMatch(task -> !task.status().equals("DONE"));
        String dateColor = card.dueDate().isBefore(LocalDate.now()) && incomplete
                ? "#dc2626"
                : card.dueDate().equals(LocalDate.now()) ? "#16a34a" : "#64748b";
        date.setStyle("-fx-font-size:17px;-fx-font-weight:bold;-fx-text-fill:" + dateColor + ";-fx-cursor:hand;");
        date.setOnMouseClicked(e -> {
            DatePicker p = new DatePicker(card.dueDate());
            p.setOnAction(x -> {
                try {
                    repository.reschedule(card.id(), p.getValue());
                    refresh();
                } catch (SQLException ex) {
                    error(ex);
                }
            });
            ContextMenu m = new ContextMenu(new CustomMenuItem(p, false));
            m.show(date, javafx.geometry.Side.BOTTOM, 0, 0);
        });
        VBox tasks = new VBox(8);
        for (TaskItem item : card.tasks()) {
            Label check = new Label("- " + item.title());
            check.setWrapText(true);
            ComboBox<String> status = new ComboBox<>(
                    FXCollections.observableArrayList(tr("not_yet_done"), tr("pending"), tr("done")));
            status.setValue(statusLabel(item.status()));
            String sc = switch (item.status()) {
                case "PENDING" -> "#fde68a";
                case "DONE" -> "#86efac";
                default -> "#d1d5db";
            };
            status.setStyle("-fx-background-color:" + sc + ";-fx-background-radius:6;");
            status.setButtonCell(new ListCell<>() {
                /** Render the selected status label with readable text. */
                @Override protected void updateItem(String v, boolean empty) {
                    super.updateItem(v, empty);
                    setText(empty ? null : v);
                    setStyle("-fx-text-fill:#111827;");
                }
            });
            status.setOnAction(e -> {
                try {
                    repository.setStatus(item.id(), statusCode(status.getValue()));
                    refresh();
                } catch (SQLException ex) {
                    error(ex);
                }
            });
            Button edit = new Button("✎");
            edit.setTooltip(new Tooltip(tr("edit")));
            edit.setOnAction(e -> editTask(item));
            Button remove = new Button("×");
            remove.setTooltip(new Tooltip(tr("delete")));
            remove.setOnAction(e -> confirmDelete(item));
            check.setMinWidth(80);
            check.setMaxWidth(Double.MAX_VALUE);
            status.setMinWidth(130);
            status.setPrefWidth(130);
            for (Button b : new Button[] {edit, remove}) {
                b.setMinWidth(Region.USE_PREF_SIZE);
            }
            HBox row = new HBox(5, check, status, edit, remove);
            row.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(check, Priority.ALWAYS);
            tasks.getChildren().add(row);
        }
        TextField add = new TextField();
        add.setPromptText(tr("add_task"));
        Button save = new Button(tr("save"));
        Runnable saveTask = () -> {
            String title = add.getText().trim();
            if (title.isEmpty()) {
                add.requestFocus();
                return;
            }
            if (confirm(tr("confirm_add"))) {
                try {
                    repository.addTask(card.dueDate(), title);
                    refresh();
                } catch (SQLException ex) {
                    error(ex);
                }
            }
        };
        save.setOnAction(e -> saveTask.run());
        add.setOnAction(e -> saveTask.run());
        HBox addRow = new HBox(8, add, save);
        HBox.setHgrow(add, Priority.ALWAYS);
        Button deleteCard = new Button(tr("delete_card"));
        deleteCard.setOnAction(e -> confirmDelete(card));
        VBox box = new VBox(16, date, new Separator(), tasks, addRow, deleteCard);
        box.setPadding(new Insets(20));
        box.setPrefWidth(380);
        box.setMinWidth(360);
        box.setMinHeight(220);
        box.getStyleClass().add("date-card");
        box.setStyle(cardStyle());
        box.setOnDragDetected(e -> {
            var d = box.startDragAndDrop(TransferMode.MOVE);
            ClipboardContent c = new ClipboardContent();
            c.putString(Long.toString(card.id()));
            d.setContent(c);
            e.consume();
        });
        box.setOnDragOver(e -> {
            if (e.getGestureSource() != box && e.getDragboard().hasString()) {
                e.acceptTransferModes(TransferMode.MOVE);
                box.setStyle(cardStyle() + "-fx-border-color:#4b83ef;");
            }
            e.consume();
        });
        box.setOnDragExited(e -> box.setStyle(cardStyle()));
        box.setOnDragDropped(e -> {
            boolean ok = false;
            try {
                long id = Long.parseLong(e.getDragboard().getString());
                if (id != card.id()) {
                    repository.swap(id, card.id());
                    ok = true;
                    refresh();
                }
            } catch (Exception ex) {
                error(ex);
            }
            e.setDropCompleted(ok);
            e.consume();
        });
        return box;
    }

    /** Display restorable cards and their remaining retention time. */
    private void showDeleted() {
        List<DateCard> deleted = repository.deletedCards();
        if (deleted.isEmpty()) {
            cards.getChildren().add(new Label(tr("no_deleted_cards")));
            return;
        }
        for (DateCard c : deleted) {
            long left = 0;
            try {
                java.time.Instant at = repository.deletedAt(c.id());
                if (at != null) {
                    left = Math.max(
                            0,
                            (long) Math.ceil(
                                    java.time.Duration.between(
                                                    java.time.Instant.now(),
                                                    at.plus(
                                                            TodoRepository.RETENTION_DAYS,
                                                            java.time.temporal.ChronoUnit.DAYS))
                                                    .toHours()
                                            / 24.0));
                }
            } catch (SQLException ex) {
                error(ex);
            }
            Label date = new Label(
                    dateLabel(c.dueDate()) + " (" + java.text.MessageFormat.format(tr("days_left"), left) + ")");
            date.setStyle("-fx-font-size:17px;-fx-font-weight:bold;");
            date.setWrapText(true);
            Label info = new Label(java.text.MessageFormat.format(tr("purge_in_days"), left));
            VBox tasks = new VBox(6);
            for (TaskItem t : c.tasks()) {
                Label l = new Label("- " + t.title() + " (" + statusLabel(t.status()) + ")");
                l.setWrapText(true);
                tasks.getChildren().add(l);
            }
            Button restore = new Button(tr("restore_card"));
            restore.setOnAction(e -> {
                if (confirm(tr("confirm_restore_card"))) {
                    try {
                        repository.restoreCard(c.id());
                        refresh();
                    } catch (SQLException ex) {
                        error(ex);
                        refresh();
                    }
                }
            });
            VBox box = new VBox(12, date, info, new Separator(), tasks, restore);
            box.setPadding(new Insets(20));
            box.setPrefWidth(380);
            box.setMinWidth(360);
            box.setStyle(cardStyle());
            cards.getChildren().add(box);
        }
    }

    /** Return the current theme’s card style. */
    private String cardStyle() {
        boolean dark = repository.setting("theme", "light").equals("dark");
        return "-fx-background-color:" + (dark ? "#262a33" : "white")
                + ";-fx-background-radius:14;-fx-border-color:" + (dark ? "#3d4350" : "#e7eaf0")
                + ";-fx-border-radius:14;-fx-effect:dropshadow(gaussian,#14213d18,14,0,0,4);";
    }

    /** Apply the selected theme to the main surfaces. */
    private void applyTheme() {
        boolean dark = repository.setting("theme", "light").equals("dark");
        root.setStyle("-fx-background-color:" + (dark ? "#171a21" : "#f4f6fa") + ";");
        if (root.getLeft() != null) {
            root.getLeft().setStyle("-fx-background:" + (dark ? "#20242c" : "#ffffff") + ";-fx-background-color:" + (dark ? "#20242c" : "#ffffff") + ";");
        }
    }

    /** Prompt for and confirm a task title change. */
    private void editTask(TaskItem item) {
        TextInputDialog d = new TextInputDialog(item.title());
        d.setTitle(tr("edit_task"));
        d.setHeaderText(tr("edit_prompt"));
        d.showAndWait().ifPresent(value -> {
            if (!value.isBlank() && confirm(tr("confirm_edit"))) {
                try {
                    repository.editTask(item.id(), value);
                    refresh();
                } catch (SQLException ex) {
                    error(ex);
                }
            }
        });
    }

    /** Confirm deletion before changing stored data. */
    private void confirmDelete(TaskItem item) {
        if (confirm(tr("confirm_delete"))) {
            try {
                repository.deleteTask(item.id());
                refresh();
            } catch (SQLException ex) {
                error(ex);
            }
        }
    }

    /** Confirm deletion before changing stored data. */
    private void confirmDelete(DateCard card) {
        if (confirm(tr("confirm_delete_card"))) {
            try {
                repository.deleteCard(card.id());
                refresh();
            } catch (SQLException ex) {
                error(ex);
            }
        }
    }

    /** Ask the user to confirm an action. */
    private boolean confirm(String message) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.YES, ButtonType.NO);
        a.setHeaderText(null);
        return a.showAndWait().filter(ButtonType.YES::equals).isPresent();
    }

    /** Normalize task titles and queries for searching. */
    private String normalizeSearch(String value) {
        return value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /** Translate a task status for display. */
    private String statusLabel(String value) {
        /** Look up a localized message. */
        return tr(switch (value) {
            case "PENDING" -> "pending";
            case "DONE" -> "done";
            default -> "not_yet_done";
        });
    }

    /** Convert a localized status label to its stored code. */
    private String statusCode(String value) {
        if (value.equals(tr("pending"))) {
            return "PENDING";
        }
        if (value.equals(tr("done"))) {
            return "DONE";
        }
        return "NOT_YET_DONE";
    }

    /** Format a date for the card header. */
    private String dateLabel(LocalDate d) {
        if (d.equals(LocalDate.now())) {
            return tr("today") + " · " + d.format(DateTimeFormatter.ofPattern("MMM dd, yyyy"));
        }
        if (d.equals(LocalDate.now().plusDays(1))) {
            return tr("tomorrow") + " · " + d.format(DateTimeFormatter.ofPattern("MMM dd, yyyy"));
        }
        return d.format(DateTimeFormatter.ofPattern("MMM dd, yyyy"));
    }

    /** Schedule recurring reminder checks. */
    private void startReminder() {
        Timeline timer = new Timeline(new KeyFrame(javafx.util.Duration.seconds(20), e -> checkReminder()));
        timer.setCycleCount(Timeline.INDEFINITE);
        timer.play();
        checkReminder();
    }

    /** Notify when the configured reminder is due. */
    private void checkReminder() {
        LocalTime due = parseReminder();
        if (repository.remindersDue(LocalDate.now(), new LocalTimeSupport(due.toString()), LocalTime.now())) {
            notifyReminder();
        }
    }

    /** Read the saved reminder time with a fallback. */
    private LocalTime parseReminder() {
        try {
            return LocalTime.parse(repository.setting("reminder_time", "18:00"));
        } catch (Exception e) {
            return LocalTime.of(18, 0);
        }
    }

    /** Install the system tray icon when supported. */
    private void installTray(Stage stage) {
        if (!java.awt.SystemTray.isSupported()) {
            return;
        }
        try {
            java.awt.PopupMenu menu = new java.awt.PopupMenu();
            java.awt.MenuItem open = new java.awt.MenuItem("Open Datebook");
            open.addActionListener(e -> Platform.runLater(() -> {
                stage.show();
                stage.toFront();
            }));
            java.awt.MenuItem quit = new java.awt.MenuItem("Quit");
            quit.addActionListener(e -> Platform.exit());
            menu.add(open);
            menu.add(quit);
            int want = java.awt.SystemTray.getSystemTray().getTrayIconSize().width;
            int size = java.util.Arrays.stream(ICON_SIZES).filter(n -> n >= want).findFirst().orElse(64);
            java.awt.Image image;
            try (var in = TodoApplication.class.getResourceAsStream("/icons/app-icon-" + size + ".png")) {
                image = javax.imageio.ImageIO.read(in);
            }
            java.awt.TrayIcon icon = new java.awt.TrayIcon(image, "Datebook", menu);
            icon.setImageAutoSize(true);
            icon.addActionListener(e -> Platform.runLater(() -> {
                stage.show();
                stage.toFront();
            }));
            java.awt.SystemTray.getSystemTray().add(icon);
            trayIcon = icon;
        } catch (Exception ignored) {
        }
    }

    /** Show a tray notification or an in-app alert. */
    private void notifyReminder() {
        // Windows often suppresses tray balloons (Focus Assist), so the modal is always shown too.
        if (trayIcon != null) {
            trayIcon.displayMessage(tr("reminder_title"), tr("reminder_body"), java.awt.TrayIcon.MessageType.INFO);
        }
        Platform.runLater(() -> {
            showTasks(LocalDate.now(), "reminder_title", "reminder_body");
        });
    }

    /** Display an error, translating known message keys. */
    private void error(Exception e) {
        String m = e.getMessage();
        if (m != null && text.containsKey(m)) {
            m = tr(m);
        }
        new Alert(Alert.AlertType.ERROR, m, ButtonType.OK).showAndWait();
    }

    /** Close the repository when the app exits. */
    @Override public void stop() {
        if (trayIcon != null) {
            java.awt.SystemTray.getSystemTray().remove(trayIcon);
        }
        repository.close();
    }

    /** Launch the JavaFX application. */
    public static void main(String[] args) {
        launch(args);
    }
}
