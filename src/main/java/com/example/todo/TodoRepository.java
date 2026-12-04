package com.example.todo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

final class TodoRepository {
    static final long RETENTION_DAYS = 30;

    private static final List<String> STATUSES = List.of("NOT_YET_DONE", "PENDING", "DONE");
    private static final String NOW_UTC = "strftime('%Y-%m-%dT%H:%M:%fZ','now')";

    private final Connection connection;

    /** Open and initialize the local database. */
    TodoRepository() {
        this(Path.of(System.getProperty("user.home"), ".todo-app", "todos.db"));
    }

    /** Open and initialize the local database. */
    TodoRepository(Path db) {
        try {
            Files.createDirectories(db.toAbsolutePath().getParent());
            connection = DriverManager.getConnection("jdbc:sqlite:" + db);
            migrate();
        } catch (SQLException | IOException e) {
            throw new IllegalStateException("Cannot open todo database", e);
        }
    }

    // ---------------------------------------------------------------- schema

    /** Create or update the database schema. */
    private void migrate() throws SQLException {
        try (Statement s = connection.createStatement()) {
            s.executeUpdate("PRAGMA foreign_keys=ON");
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS task_cards(
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        due_date TEXT NOT NULL UNIQUE,
                        sort_order INTEGER NOT NULL DEFAULT 0)""");
            if (!hasColumn(s, "task_cards", "deleted_at")) {
                s.executeUpdate("ALTER TABLE task_cards ADD COLUMN deleted_at TEXT");
            }
            s.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS task_items(
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        card_id INTEGER NOT NULL REFERENCES task_cards(id) ON DELETE CASCADE,
                        title TEXT NOT NULL CHECK(length(trim(title))>0),
                        is_checked INTEGER NOT NULL DEFAULT 0,
                        status TEXT NOT NULL DEFAULT 'NOT_YET_DONE'
                            CHECK(status IN ('NOT_YET_DONE','PENDING','DONE')))""");
            purgeExpired();
            tryExecute(s, "ALTER TABLE task_items ADD COLUMN status TEXT NOT NULL DEFAULT 'NOT_YET_DONE'");
            tryExecute(s, "UPDATE task_items SET status='DONE' WHERE is_checked=1 AND status='NOT_YET_DONE'");
            s.executeUpdate("CREATE TABLE IF NOT EXISTS settings(key TEXT PRIMARY KEY,value TEXT NOT NULL)");
            migrateLegacy(s);
        }
    }

    /** Check whether a table has a column. */
    private static boolean hasColumn(Statement s, String table, String column) throws SQLException {
        try (ResultSet columns = s.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (columns.next()) {
                if (columns.getString("name").equals(column)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Migrations that may already be applied; failure is expected and harmless. */
    private static void tryExecute(Statement s, String sql) {
        try {
            s.executeUpdate(sql);
        } catch (SQLException ignored) {
            // already applied
        }
    }

    /** Import the legacy task table once. */
    private void migrateLegacy(Statement s) throws SQLException {
        try (ResultSet t = s.executeQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='todos'")) {
            if (!t.next()) {
                return;
            }
        }
        try (ResultSet m = s.executeQuery("SELECT value FROM settings WHERE key='legacy_migrated'")) {
            if (m.next()) {
                return;
            }
        }
        connection.setAutoCommit(false);
        try (ResultSet r = s.executeQuery("SELECT id,title,done,due_date FROM todos ORDER BY due_date,id")) {
            while (r.next()) {
                long cardId = cardId(LocalDate.parse(r.getString("due_date")));
                boolean done = r.getInt("done") != 0;
                try (PreparedStatement p = connection.prepareStatement(
                        "INSERT INTO task_items(id,card_id,title,is_checked,status) VALUES(?,?,?,?,?)")) {
                    p.setLong(1, r.getLong("id"));
                    p.setLong(2, cardId);
                    p.setString(3, r.getString("title"));
                    p.setInt(4, r.getInt("done"));
                    p.setString(5, done ? "DONE" : "NOT_YET_DONE");
                    p.executeUpdate();
                }
            }
            try (PreparedStatement p =
                    connection.prepareStatement("INSERT INTO settings(key,value) VALUES('legacy_migrated','true')")) {
                p.executeUpdate();
            }
            connection.commit();
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    // ----------------------------------------------------------------- cards

    /** Return active cards and their tasks. */
    List<DateCard> cards() {
        return readCards(false);
    }

    /** Return cards still in the retention period. */
    List<DateCard> deletedCards() {
        return readCards(true);
    }

    /** Read either active or deleted cards, purging expired cards first. */
    private List<DateCard> readCards(boolean deleted) {
        String sql = "SELECT id,due_date,sort_order FROM task_cards WHERE deleted_at IS "
                + (deleted ? "NOT NULL" : "NULL")
                + " ORDER BY due_date,sort_order";
        List<DateCard> out = new ArrayList<>();
        try {
            purgeExpired();
            try (Statement s = connection.createStatement();
                    ResultSet r = s.executeQuery(sql)) {
                while (r.next()) {
                    long id = r.getLong("id");
                    out.add(new DateCard(
                            id, LocalDate.parse(r.getString("due_date")), r.getInt("sort_order"), tasksOf(id)));
                }
            }
            return out;
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot read cards", e);
        }
    }

    /** Read the tasks belonging to a card. */
    private List<TaskItem> tasksOf(long cardId) throws SQLException {
        List<TaskItem> items = new ArrayList<>();
        try (PreparedStatement p = connection.prepareStatement(
                "SELECT id,title,is_checked,status FROM task_items WHERE card_id=? ORDER BY id")) {
            p.setLong(1, cardId);
            try (ResultSet t = p.executeQuery()) {
                while (t.next()) {
                    items.add(new TaskItem(
                            t.getLong("id"), t.getString("title"), t.getInt("is_checked") != 0, t.getString("status")));
                }
            }
        }
        return items;
    }

    /** Returns the card for this date, creating it if needed. Fails if a deleted card holds the date. */
    private long cardId(LocalDate date) throws SQLException {
        purgeExpired();
        try (PreparedStatement p = connection.prepareStatement(
                "INSERT INTO task_cards(due_date) VALUES(?) ON CONFLICT(due_date) DO NOTHING")) {
            p.setString(1, date.toString());
            p.executeUpdate();
        }
        try (PreparedStatement p =
                connection.prepareStatement("SELECT id,deleted_at FROM task_cards WHERE due_date=?")) {
            p.setString(1, date.toString());
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    throw new SQLException("Cannot create date card");
                }
                if (r.getString(2) != null) {
                    throw new SQLException("deleted_date_conflict");
                }
                return r.getLong(1);
            }
        }
    }

    /** Create a card for the given date if needed. */
    void addCard(LocalDate date) throws SQLException {
        cardId(date);
    }

    /** Move tasks to the target date in a transaction. */
    void reschedule(long id, LocalDate date) throws SQLException {
        connection.setAutoCommit(false);
        try {
            long target = cardId(date);
            if (target != id) {
                try (PreparedStatement p =
                        connection.prepareStatement("UPDATE task_items SET card_id=? WHERE card_id=?")) {
                    p.setLong(1, target);
                    p.setLong(2, id);
                    p.executeUpdate();
                }
                try (PreparedStatement p = connection.prepareStatement("DELETE FROM task_cards WHERE id=?")) {
                    p.setLong(1, id);
                    p.executeUpdate();
                }
            }
            connection.commit();
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    /** Swap the sort order of two cards in a transaction. */
    void swap(long id, long target) throws SQLException {
        connection.setAutoCommit(false);
        try {
            int orderOfId;
            int orderOfTarget;
            try (PreparedStatement p =
                    connection.prepareStatement("SELECT id,sort_order FROM task_cards WHERE id IN (?,?)")) {
                p.setLong(1, id);
                p.setLong(2, target);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) {
                        throw new SQLException("Card not found");
                    }
                    long firstId = r.getLong(1);
                    int firstOrder = r.getInt(2);
                    if (!r.next()) {
                        throw new SQLException("Card not found");
                    }
                    int secondOrder = r.getInt(2);
                    orderOfId = firstId == id ? firstOrder : secondOrder;
                    orderOfTarget = firstId == target ? firstOrder : secondOrder;
                }
            }
            try (PreparedStatement p = connection.prepareStatement(
                    "UPDATE task_cards SET sort_order=CASE id WHEN ? THEN ? WHEN ? THEN ? END WHERE id IN (?,?)")) {
                p.setLong(1, id);
                p.setInt(2, orderOfTarget);
                p.setLong(3, target);
                p.setInt(4, orderOfId);
                p.setLong(5, id);
                p.setLong(6, target);
                p.executeUpdate();
            }
            connection.commit();
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    // ---------------------------------------------------------- soft delete

    /** Mark a card as deleted without removing its tasks. */
    void deleteCard(long id) throws SQLException {
        update("UPDATE task_cards SET deleted_at=" + NOW_UTC + " WHERE id=? AND deleted_at IS NULL", id);
    }

    /** Permanently remove expired cards and their tasks. */
    void purgeExpired() throws SQLException {
        try (Statement s = connection.createStatement()) {
            s.executeUpdate("DELETE FROM task_cards WHERE deleted_at IS NOT NULL "
                    + "AND deleted_at <= strftime('%Y-%m-%dT%H:%M:%fZ','now','-" + RETENTION_DAYS + " days')");
        }
    }

    /** Return the deletion time of a deleted card. */
    Instant deletedAt(long id) throws SQLException {
        try (PreparedStatement p = connection.prepareStatement(
                "SELECT deleted_at FROM task_cards WHERE id=? AND deleted_at IS NOT NULL")) {
            p.setLong(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? Instant.parse(r.getString(1)) : null;
            }
        }
    }

    /** Id of the soft-deleted card holding this date, or -1. */
    long deletedCardId(LocalDate date) throws SQLException {
        purgeExpired();
        try (PreparedStatement p = connection.prepareStatement(
                "SELECT id FROM task_cards WHERE due_date=? AND deleted_at IS NOT NULL")) {
            p.setString(1, date.toString());
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getLong(1) : -1;
            }
        }
    }

    /** Restore a deleted card if it has not expired. */
    void restoreCard(long id) throws SQLException {
        purgeExpired();
        try (PreparedStatement p = connection.prepareStatement(
                "UPDATE task_cards SET deleted_at=NULL WHERE id=? AND deleted_at IS NOT NULL")) {
            p.setLong(1, id);
            if (p.executeUpdate() == 0) {
                throw new SQLException("deleted_card_expired");
            }
        }
    }

    // ----------------------------------------------------------------- tasks

    /** Add a task to the date card. */
    void addTask(LocalDate date, String title) throws SQLException {
        long cardId = cardId(date);
        try (PreparedStatement p =
                connection.prepareStatement("INSERT INTO task_items(card_id,title) VALUES(?,?)")) {
            p.setLong(1, cardId);
            p.setString(2, title.trim());
            p.executeUpdate();
        }
    }

    /** Update a task title. */
    void editTask(long id, String title) throws SQLException {
        try (PreparedStatement p = connection.prepareStatement("UPDATE task_items SET title=? WHERE id=?")) {
            p.setString(1, title.trim());
            p.setLong(2, id);
            p.executeUpdate();
        }
    }

    /** Permanently remove a task. */
    void deleteTask(long id) throws SQLException {
        update("DELETE FROM task_items WHERE id=?", id);
    }

    /** Update the legacy checkbox field. */
    void toggleTask(long id, boolean checked) throws SQLException {
        try (PreparedStatement p = connection.prepareStatement("UPDATE task_items SET is_checked=? WHERE id=?")) {
            p.setInt(1, checked ? 1 : 0);
            p.setLong(2, id);
            p.executeUpdate();
        }
    }

    /** Validate and save a task status. */
    void setStatus(long id, String status) throws SQLException {
        if (!STATUSES.contains(status)) {
            throw new IllegalArgumentException("Invalid status");
        }
        try (PreparedStatement p = connection.prepareStatement("UPDATE task_items SET status=? WHERE id=?")) {
            p.setString(1, status);
            p.setLong(2, id);
            p.executeUpdate();
        }
    }

    // -------------------------------------------------------------- settings

    /** Read a setting or return its fallback. */
    String setting(String key, String fallback) {
        try (PreparedStatement p = connection.prepareStatement("SELECT value FROM settings WHERE key=?")) {
            p.setString(1, key);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getString(1) : fallback;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Insert or update a setting. */
    void setSetting(String key, String value) throws SQLException {
        try (PreparedStatement p = connection.prepareStatement(
                "INSERT INTO settings(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value")) {
            p.setString(1, key);
            p.setString(2, value);
            p.executeUpdate();
        }
    }

    // ------------------------------------------------------------- reminders

    /** Check whether any active past card has unfinished tasks. */
    boolean overdue() {
        try (PreparedStatement p = connection.prepareStatement("""
                SELECT 1 FROM task_items i JOIN task_cards c ON c.id=i.card_id
                WHERE c.deleted_at IS NULL AND c.due_date<? AND i.status<>'DONE' LIMIT 1""")) {
            p.setString(1, LocalDate.now().toString());
            try (ResultSet r = p.executeQuery()) {
                return r.next();
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** True once per day and reminder time, only when that day's card has a task not DONE. */
    boolean remindersDue(LocalDate date, LocalTimeSupport time, java.time.LocalTime now) {
        if (!Boolean.parseBoolean(setting("reminder_enabled", "true"))
                || now.isBefore(java.time.LocalTime.parse(time.value()))) {
            return false;
        }
        boolean hasUnfinishedToday = cards().stream()
                .filter(c -> c.dueDate().equals(date))
                .anyMatch(c -> c.tasks().stream().anyMatch(t -> !t.status().equals("DONE")));
        if (!hasUnfinishedToday) {
            return false;
        }
        String sentKey = "reminder_last:" + date;
        String lastTime = setting(sentKey, "");
        if (lastTime.equals(time.value()) || (lastTime.isEmpty()
                && setting("reminded:" + date + ":" + time.value(), "false").equals("true"))) {
            return false;
        }
        try {
            setSetting(sentKey, time.value());
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    /** Close the database connection. */
    void close() {
        try {
            connection.close();
        } catch (SQLException ignored) {
            // nothing useful to do on close
        }
    }

    /** Run a statement with one ID parameter. */
    private void update(String sql, long id) throws SQLException {
        try (PreparedStatement p = connection.prepareStatement(sql)) {
            p.setLong(1, id);
            p.executeUpdate();
        }
    }
}

record LocalTimeSupport(String value) {}
