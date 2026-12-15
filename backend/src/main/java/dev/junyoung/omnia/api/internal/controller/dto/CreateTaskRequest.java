package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.UUID;

/** priority를 생략하면 MEDIUM이다. */
public record CreateTaskRequest(UUID parentId, String title, String description, String priority) {
}
