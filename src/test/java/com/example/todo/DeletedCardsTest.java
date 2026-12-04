package com.example.todo;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.sql.*;
import java.time.LocalDate;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class DeletedCardsTest {
    @TempDir Path dir;
    Path db; TodoRepository repo;
    static final LocalDate D=LocalDate.of(2020,1,1);

    @BeforeEach void open(){db=dir.resolve("t.db");repo=new TodoRepository(db);}
    @AfterEach void close(){repo.close();}

    long id()throws Exception{return repo.cards().stream().filter(c->c.dueDate().equals(D)).findFirst().orElseThrow().id();}
    void exec(String sql)throws Exception{try(Connection c=DriverManager.getConnection("jdbc:sqlite:"+db);Statement s=c.createStatement()){s.executeUpdate(sql);}}

    @Test void softDeleteHidesAndRestores()throws Exception{
        repo.addTask(D,"a");long id=id();repo.deleteCard(id);
        assertTrue(repo.cards().isEmpty());assertEquals(1,repo.deletedCards().size());assertEquals(1,repo.deletedCards().get(0).tasks().size());
        repo.restoreCard(id);assertEquals(1,repo.cards().size());assertTrue(repo.deletedCards().isEmpty());
    }
    @Test void remindersAndOverdueIgnoreDeleted()throws Exception{
        repo.addTask(D,"a");assertTrue(repo.overdue());repo.deleteCard(id());assertFalse(repo.overdue());
        LocalDate today=LocalDate.now();repo.addTask(today,"b");repo.deleteCard(repo.cards().get(0).id());
        assertFalse(repo.remindersDue(today,new LocalTimeSupport("00:00"), java.time.LocalTime.of(23, 59)));
    }
    @Test void dateReuseBlockedWhileDeleted()throws Exception{
        repo.addTask(D,"a");long id=id();repo.deleteCard(id);
        assertEquals(id,repo.deletedCardId(D));
        assertThrows(SQLException.class,()->repo.addCard(D));
        assertThrows(SQLException.class,()->repo.addTask(D,"x"));
        repo.addTask(D.plusDays(1),"y");long other=repo.cards().get(0).id();
        assertThrows(SQLException.class,()->repo.reschedule(other,D));
        assertEquals(1,repo.cards().size());
    }
    @Test void purgeAfter30Days()throws Exception{
        repo.addTask(D,"a");long id=id();repo.deleteCard(id);
        exec("UPDATE task_cards SET deleted_at=strftime('%Y-%m-%dT%H:%M:%fZ','now','-29 days')");
        assertEquals(1,repo.deletedCards().size());
        exec("UPDATE task_cards SET deleted_at=strftime('%Y-%m-%dT%H:%M:%fZ','now','-31 days')");
        assertTrue(repo.deletedCards().isEmpty());
        assertThrows(SQLException.class,()->repo.restoreCard(id));
        repo.addCard(D);assertEquals(1,repo.cards().size()); // date free again
        exec("SELECT 1");
    }
    @Test void migrationIdempotentAndPreservesData()throws Exception{
        repo.close();
        exec("DROP TABLE task_items");exec("DROP TABLE task_cards");
        exec("CREATE TABLE task_cards(id INTEGER PRIMARY KEY AUTOINCREMENT,due_date TEXT NOT NULL UNIQUE,sort_order INTEGER NOT NULL DEFAULT 0)");
        exec("CREATE TABLE task_items(id INTEGER PRIMARY KEY AUTOINCREMENT,card_id INTEGER NOT NULL REFERENCES task_cards(id) ON DELETE CASCADE,title TEXT NOT NULL,is_checked INTEGER NOT NULL DEFAULT 0,status TEXT NOT NULL DEFAULT 'NOT_YET_DONE')");
        exec("INSERT INTO task_cards(due_date) VALUES('2020-01-01')");exec("INSERT INTO task_items(card_id,title) VALUES(1,'old')");
        repo=new TodoRepository(db);repo.close();repo=new TodoRepository(db); // twice
        assertEquals(1,repo.cards().size());assertEquals("old",repo.cards().get(0).tasks().get(0).title());
    }
}
