package dev.junyoung.omnia.mcp.internal.project;

import java.util.List;

import dev.junyoung.omnia.project.note.TaskNoteView;
import dev.junyoung.omnia.project.task.TaskView;

public record ProjectTaskResult(TaskView task, List<TaskView> children, List<TaskNoteView> notes) {
}
