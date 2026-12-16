package dev.junyoung.omnia.mcp.internal.project;

import java.util.List;

import dev.junyoung.omnia.project.task.TaskView;

public record ProjectTaskListResult(List<TaskView> tasks) {
}
