package dev.junyoung.omnia.mcp.internal.project;

import java.util.List;

public record ProjectTaskResult(TaskResult task, List<TaskResult> children, List<TaskNoteResult> notes) {
}
