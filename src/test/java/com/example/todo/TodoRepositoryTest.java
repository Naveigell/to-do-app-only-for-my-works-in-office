package com.example.todo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TodoRepositoryTest {

    private static final LocalDate PAST = LocalDate.of(2020, 1, 1);

    @TempDir
    Path dir;

    private Path db;
    private TodoRepository repo;

    @BeforeEach
    void open() {
        db = dir.resolve("test.db");
        repo = new TodoRepository(db);
    }

    @AfterEach
    void close() {
        repo.close();
    }

    @Test
    void oneCardPerDate() throws Exception {
        repo.addCard(PAST);
        repo.addCard(PAST);
        repo.addTask(PAST, "a");

        assertEquals(1, repo.cards().size());
        assertEquals(1, repo.cards().get(0).tasks().size());
    }

    @Test
    void newTaskDefaultsToNotYetDone() throws Exception {
        repo.addTask(PAST, "a");

        assertEquals("NOT_YET_DONE", firstTask().status());
    }

    @Test
    void setStatusPersistsEachValue() throws Exception {
        repo.addTask(PAST, "a");
        long id = firstTask().id();

        for (String status : new String[] {"PENDING", "DONE", "NOT_YET_DONE"}) {
            repo.setStatus(id, status);
            assertEquals(status, firstTask().status());
        }
    }

    @Test
    void setStatusRejectsUnknownValue() throws Exception {
        repo.addTask(PAST, "a");

        assertThrows(IllegalArgumentException.class, () -> repo.setStatus(firstTask().id(), "BOGUS"));
    }

    @Test
    void databaseRejectsBlankTitle() {
        assertThrows(SQLException.class, () -> repo.addTask(PAST, "   "));
    }

    @Test
    void editTaskTrimsAndSaves() throws Exception {
        repo.addTask(PAST, "a");
        repo.editTask(firstTask().id(), "  b  ");

        assertEquals("b", firstTask().title());
    }

    @Test
    void deleteTaskRemovesOnlyThatTask() throws Exception {
        repo.addTask(PAST, "a");
        repo.addTask(PAST, "b");
        repo.deleteTask(firstTask().id());

        assertEquals(1, repo.cards().get(0).tasks().size());
        assertEquals("b", firstTask().title());
    }

    @Test
    void rescheduleMovesTasksToNewDate() throws Exception {
        LocalDate target = PAST.plusDays(5);
        repo.addTask(PAST, "a");
        repo.reschedule(repo.cards().get(0).id(), target);

        assertEquals(1, repo.cards().size());
        assertEquals(target, repo.cards().get(0).dueDate());
        assertEquals("a", firstTask().title());
    }

    @Test
    void rescheduleMergesIntoExistingCard() throws Exception {
        LocalDate target = PAST.plusDays(5);
        repo.addTask(PAST, "a");
        repo.addTask(target, "b");
        repo.reschedule(cardOn(PAST), target);

        assertEquals(1, repo.cards().size());
        assertEquals(2, repo.cards().get(0).tasks().size());
    }

    @Test
    void swapExchangesSortOrder() throws Exception {
        repo.addTask(PAST, "a");
        repo.addTask(PAST.plusDays(1), "b");
        exec("UPDATE task_cards SET sort_order=1 WHERE due_date='" + PAST + "'");
        exec("UPDATE task_cards SET sort_order=2 WHERE due_date='" + PAST.plusDays(1) + "'");

        repo.swap(cardOn(PAST), cardOn(PAST.plusDays(1)));

        assertEquals(2, sortOrder(PAST));
        assertEquals(1, sortOrder(PAST.plusDays(1)));
    }

    @Test
    void swapUnknownCardFailsWithoutChange() throws Exception {
        repo.addTask(PAST, "a");

        assertThrows(SQLException.class, () -> repo.swap(cardOn(PAST), 9999));
    }

    @Test
    void settingsFallBackThenPersist() throws Exception {
        assertEquals("light", repo.setting("theme", "light"));

        repo.setSetting("theme", "dark");
        repo.setSetting("theme", "light");
        repo.setSetting("reminder_time", "09:30");

        assertEquals("light", repo.setting("theme", "dark"));
        assertEquals("09:30", repo.setting("reminder_time", "18:00"));
    }

    @Test
    void settingsSurviveReopen() throws Exception {
        repo.setSetting("language", "id");
        repo.close();
        repo = new TodoRepository(db);

        assertEquals("id", repo.setting("language", "en"));
    }

    @Test
    void overdueOnlyForPastCardsWithUndoneTasks() throws Exception {
        assertFalse(repo.overdue());

        repo.addTask(LocalDate.now(), "today");
        assertFalse(repo.overdue());

        repo.addTask(PAST, "old");
        assertTrue(repo.overdue());

        repo.setStatus(taskOn(PAST), "PENDING");
        assertTrue(repo.overdue());

        repo.setStatus(taskOn(PAST), "DONE");
        assertFalse(repo.overdue());
    }

    @Test
    void reminderFiresOncePerDay() throws Exception {
        LocalDate today = LocalDate.now();
        LocalTimeSupport time = new LocalTimeSupport("18:00");
        repo.addTask(today, "a");

        assertTrue(repo.remindersDue(today, time, java.time.LocalTime.of(23, 59)));
        assertFalse(repo.remindersDue(today, time, java.time.LocalTime.of(23, 59)));
    }

    @Test
    void reminderWaitsUntilConfiguredTime() throws Exception {
        LocalDate today = LocalDate.now();
        LocalTimeSupport time = new LocalTimeSupport("18:00");
        repo.addTask(today, "a");

        assertFalse(repo.remindersDue(today, time, java.time.LocalTime.of(17, 59)));
        assertTrue(repo.remindersDue(today, time, java.time.LocalTime.of(18, 0)));
    }

    @Test
    void reminderFiresAgainWhenTimeChanged() throws Exception {
        LocalDate today = LocalDate.now();
        java.time.LocalTime now = java.time.LocalTime.of(23, 59);
        repo.addTask(today, "a");

        assertTrue(repo.remindersDue(today, new LocalTimeSupport("18:00"), now));
        assertTrue(repo.remindersDue(today, new LocalTimeSupport("19:00"), now));
        assertFalse(repo.remindersDue(today, new LocalTimeSupport("19:00"), now));
    }

    @Test
    void reminderDisabledSilentAndPersists() throws Exception {
        LocalDate today = LocalDate.now();
        LocalTimeSupport time = new LocalTimeSupport("18:00");
        java.time.LocalTime now = java.time.LocalTime.of(23, 59);
        repo.addTask(today, "a");
        repo.setSetting("reminder_enabled", "false");
        repo.close();
        repo = new TodoRepository(db);

        assertFalse(repo.remindersDue(today, time, now));
        repo.setSetting("reminder_enabled", "true");
        assertTrue(repo.remindersDue(today, time, now));
    }

    @Test
    void reminderSilentWhenTodayAllDone() throws Exception {
        LocalDate today = LocalDate.now();
        repo.addTask(today, "a");
        repo.setStatus(taskOn(today), "DONE");

        assertFalse(repo.remindersDue(today, new LocalTimeSupport("18:00"), java.time.LocalTime.of(23, 59)));
    }

    @Test
    void reminderSilentWithoutTodayCard() throws Exception {
        repo.addTask(PAST, "old");

        assertFalse(repo.remindersDue(LocalDate.now(), new LocalTimeSupport("18:00"), java.time.LocalTime.of(23, 59)));
    }

    @Test
    void deletingCardCascadesToTasksWhenPurged() throws Exception {
        repo.addTask(PAST, "a");
        repo.deleteCard(cardOn(PAST));
        exec("UPDATE task_cards SET deleted_at=strftime('%Y-%m-%dT%H:%M:%fZ','now','-31 days')");

        assertTrue(repo.deletedCards().isEmpty());
        assertEquals(0, count("task_items"));
    }

    private TaskItem firstTask() {
        return repo.cards().get(0).tasks().get(0);
    }

    private long cardOn(LocalDate date) {
        return repo.cards().stream().filter(c -> c.dueDate().equals(date)).findFirst().orElseThrow().id();
    }

    private long taskOn(LocalDate date) {
        return repo.cards().stream()
                .filter(c -> c.dueDate().equals(date))
                .findFirst()
                .orElseThrow()
                .tasks()
                .get(0)
                .id();
    }

    private int sortOrder(LocalDate date) {
        return repo.cards().stream()
                .filter(c -> c.dueDate().equals(date))
                .findFirst()
                .orElseThrow()
                .sortOrder();
    }

    private int count(String table) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db);
                Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT COUNT(*) FROM " + table)) {
            return r.getInt(1);
        }
    }

    private void exec(String sql) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db);
                Statement s = c.createStatement()) {
            s.executeUpdate(sql);
        }
    }
}
