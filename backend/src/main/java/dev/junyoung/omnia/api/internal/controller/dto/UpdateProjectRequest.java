package dev.junyoung.omnia.api.internal.controller.dto;

/** 생략한 필드는 바꾸지 않는다. 저장소 주소를 지우려면 clearRepositoryUrl을 true로 준다. */
public record UpdateProjectRequest(String name, String description, String goal, String repositoryUrl,
	Boolean clearRepositoryUrl, String status) {
}
