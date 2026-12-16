package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.UUID;

/** 생략한 필드는 바꾸지 않는다. 최상위로 옮기려면 detachFromParent를 true로 준다. */
public record UpdateTaskRequest(Integer expectedVersion, String title, String description, String status,
	String priority, UUID parentId, Boolean detachFromParent) {
}
