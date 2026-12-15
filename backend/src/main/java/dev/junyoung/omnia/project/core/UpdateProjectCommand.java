package dev.junyoung.omnia.project.core;

import java.util.UUID;

/**
 * 프로젝트 수정 요청. null인 필드는 바꾸지 않는다. 저장소 주소를 지우려면 clearRepositoryUrl을 true로 준다.
 * agentId가 null이면 사용자가 수정한 것이다.
 */
public record UpdateProjectCommand(
	UUID id,
	String name,
	String description,
	String goal,
	String repositoryUrl,
	boolean clearRepositoryUrl,
	ProjectStatus status,
	UUID agentId
) {

	public UpdateProjectCommand {
		if (id == null) {
			throw new IllegalArgumentException("id must not be null");
		}
		repositoryUrl = ProjectRules.repositoryUrl(repositoryUrl);
		if (repositoryUrl != null && clearRepositoryUrl) {
			throw new IllegalArgumentException("repositoryUrl and clearRepositoryUrl are mutually exclusive");
		}
		if (name == null && description == null && goal == null && repositoryUrl == null
			&& !clearRepositoryUrl && status == null) {
			throw new IllegalArgumentException("at least one field must be provided");
		}
		name = name == null ? null : ProjectRules.name(name);
	}
}
