package com.example.todo;

import java.time.LocalDate;
import java.util.List;

record TaskItem(long id, String title, boolean checked, String status) {}
record DateCard(long id, LocalDate dueDate, int sortOrder, List<TaskItem> tasks) {}
