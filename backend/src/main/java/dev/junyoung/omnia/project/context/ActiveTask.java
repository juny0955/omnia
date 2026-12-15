package dev.junyoung.omnia.project.context;

import java.util.UUID;

import dev.junyoung.omnia.project.task.TaskPriority;
import dev.junyoung.omnia.project.task.TaskStatus;

public record ActiveTask(UUID id, UUID parentId, String title, TaskStatus status, TaskPriority priority) {
}
