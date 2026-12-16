package dev.junyoung.omnia.curation.internal.processing;

import static org.assertj.core.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.ProjectProposal;
import dev.junyoung.omnia.curation.internal.executor.ProjectDecision;
import dev.junyoung.omnia.curation.internal.executor.ProjectDecision.*;
import dev.junyoung.omnia.project.document.DocumentType;

@DisplayName("프로젝트 제안 검증")
class ProjectDecisionValidatorTests {
	private final UUID id = UUID.randomUUID();
	private final UUID project = UUID.randomUUID();
	private final ProjectDecisionValidator validator = new ProjectDecisionValidator(2, 5);

	private Change update(UUID target, String title, String body) {
		return new Change(ChangeType.UPDATE, target, title, body, null);
	}

	private ProjectProposal proposal(List<Change> changes, Map<UUID, Integer> read, Set<UUID> truncated) {
		return new ProjectProposal(new ProjectDecision(Action.COMPLETE, null, changes), read, truncated, null, null);
	}

	@Test
	@DisplayName("읽은 버전을 수정 명령에 포함한다")
	void carriesVersion() {
		var result = validator.validate(proposal(List.of(update(id, "제목", "본문")), Map.of(id, 7), Set.of()), project, null);
		var change = (ProjectDecisionValidator.Update) result.changes().getFirst();
		assertThat(change.command().expectedVersion()).isEqualTo(7);
	}

	@Test
	@DisplayName("읽지 않은 문서와 잘린 본문과 중복 수정을 거부한다")
	void rejectsUnsafeUpdates() {
		assertThatThrownBy(() -> validator.validate(proposal(List.of(update(id, "제목", null)), Map.of(), Set.of()), project, null))
			.isInstanceOf(InvalidDecisionException.class);
		assertThatThrownBy(() -> validator.validate(proposal(List.of(update(id, null, "본문")), Map.of(id, 1), Set.of(id)),
				project, null))
			.isInstanceOf(InvalidDecisionException.class);
		assertThatThrownBy(() -> validator.validate(proposal(List.of(update(id, "하나", null), update(id, "둘", null)), Map.of(id, 1), Set.of()),
				project, null))
			.isInstanceOf(InvalidDecisionException.class);
		assertThat(validator.validate(proposal(List.of(update(id, "제목", null)), Map.of(id, 1), Set.of(id)), project, null).changes())
			.hasSize(1);
	}

	@Test
	@DisplayName("생성과 수정의 빈 본문과 길이 초과를 거부한다")
	void validatesBody() {
		for (String body : List.of("", " \n", "123456")) {
			Change create = new Change(ChangeType.CREATE, null, "제목", body, DocumentType.NOTE);
			assertThatThrownBy(() -> validator.validate(proposal(List.of(create), Map.of(), Set.of()), project, null))
				.isInstanceOf(InvalidDecisionException.class);
			assertThatThrownBy(() -> validator.validate(proposal(List.of(update(id, null, body)), Map.of(id, 1), Set.of()),
				project, null))
				.isInstanceOf(InvalidDecisionException.class);
		}
		Change create = new Change(ChangeType.CREATE, null, "제목", "12345", DocumentType.NOTE);
		assertThat(validator.validate(proposal(List.of(create), Map.of(), Set.of()), project, null).changes())
			.hasSize(1);
		assertThat(validator.validate(proposal(List.of(update(id, null, "12345")), Map.of(id, 1), Set.of()), project, null).changes())
			.hasSize(1);
	}

	@Test
	@DisplayName("제목 길이와 변경 개수와 생성 필드를 검증한다")
	void validatesLimits() {
		Change create = new Change(ChangeType.CREATE, null, "제목", "본문", DocumentType.NOTE);
		assertThat(validator.validate(proposal(List.of(create), Map.of(), Set.of()), project, null).changes())
			.hasSize(1);
		Change longTitle = new Change(ChangeType.CREATE, null, "가".repeat(201), "본문", DocumentType.NOTE);
		assertThatThrownBy(() -> validator.validate(proposal(List.of(longTitle), Map.of(), Set.of()), project, null))
			.isInstanceOf(InvalidDecisionException.class);
		assertThatThrownBy(() -> validator.validate(proposal(List.of(create, create, create), Map.of(), Set.of()), project, null))
			.isInstanceOf(InvalidDecisionException.class);
	}
}
