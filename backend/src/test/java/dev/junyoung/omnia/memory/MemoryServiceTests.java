package dev.junyoung.omnia.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("기억 서비스")
class MemoryServiceTests {
	@Autowired MemoryService service;
	@Autowired JdbcClient jdbc;

	private static MemoryDraft global(String title) {
		return new MemoryDraft(title, "항상 한국어로 답한다", "GLOBAL", null);
	}

	private UUID experience(String observation) {
		return service.observe(new ExperienceView(null, "PREFERENCE", "문서 작성", observation, null, null, null, null));
	}

	private MemoryView active(MemoryDraft draft) {
		MemoryView m = service.propose(draft, List.of());
		return service.change(m.id(), m.version(), "APPROVE", null);
	}

	@Test
	@DisplayName("제안한 기억은 근거와 함께 CANDIDATE로 저장되고 검색되지 않는다")
	void proposesCandidateWithEvidence() {
		UUID e = experience("한국어 선호");

		MemoryView m = service.propose(global("mem-propose-lang"), List.of(e, e));

		assertThat(m.status()).isEqualTo("CANDIDATE");
		assertThat(m.version()).isEqualTo(1);
		assertThat(service.evidence(m.id())).extracting(ExperienceView::id).containsExactly(e);
		assertThat(service.search(new MemoryAudience(null, null, null, null), "mem-propose-lang")).isEmpty();
		assertThat(service.list()).extracting(MemoryView::id).contains(m.id());
	}

	@Test
	@DisplayName("없는 근거 id나 잘못된 입력은 거부한다")
	void rejectsInvalidInput() {
		assertThatThrownBy(() -> service.propose(global("t"), List.of(UUID.randomUUID())))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.propose(new MemoryDraft("t", "c", "GLOBAL", "x"), List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.propose(new MemoryDraft("t", "c", "PROJECT", "not-uuid"), List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.propose(new MemoryDraft("t", "c", "TOOL", null), List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.propose(new MemoryDraft("t", "c", "OTHER", null), List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.propose(new MemoryDraft("t".repeat(201), "c", "GLOBAL", null), List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.propose(new MemoryDraft("t", "c".repeat(4001), "GLOBAL", null), List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.observe(new ExperienceView(null, "BAD", "c", "o", null, null, null, null)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("자격 증명이 든 기억은 거부하고 경험은 가려서 저장한다")
	void handlesCredentials() {
		assertThatThrownBy(() -> service.propose(new MemoryDraft("t", "api_key=abcd1234", "GLOBAL", null), List.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.propose(new MemoryDraft("t", "Bearer abcdefghijklmnop1234", "GLOBAL", null), List.of()))
			.isInstanceOf(IllegalArgumentException.class);

		UUID e = service.observe(new ExperienceView(null, "FAILURE", "배포", "password: hunter2 로 실패", null,
			null, null, null));

		assertThat(service.experiences()).filteredOn(x -> x.id().equals(e)).singleElement()
			.satisfies(x -> assertThat(x.observation()).doesNotContain("hunter2").contains("[REDACTED]"));
	}

	@Test
	@DisplayName("경험 목록의 processed는 결론·중복·근거 연결일 때만 true다")
	void marksProcessedExperiences() {
		UUID untouched = experience("미분석");
		UUID held = experience("보류");
		UUID resolved = experience("결론");
		UUID duplicate = experience("중복");
		UUID linked = experience("근거");
		learning(held, "COUNTED", null);
		learning(resolved, "COUNTED", "SUPPRESSED");
		learning(duplicate, "DUPLICATE", null);
		service.propose(global("mem-processed"), List.of(linked));

		assertThat(service.experiences()).filteredOn(x -> Set.of(untouched, held, resolved, duplicate, linked).contains(x.id()))
			.extracting(ExperienceListItem::id, ExperienceListItem::processed)
			.containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(untouched, false),
				org.assertj.core.groups.Tuple.tuple(held, false), org.assertj.core.groups.Tuple.tuple(resolved, true),
				org.assertj.core.groups.Tuple.tuple(duplicate, true), org.assertj.core.groups.Tuple.tuple(linked, true));
	}

	private void learning(UUID id, String status, String resolution) {
		jdbc.sql("INSERT INTO memory.learning_experience (experience_id, dedup_key, task_key, status, resolution) VALUES (:id, :id::text, 't', :s, :r)")
			.param("id", id).param("s", status).param("r", resolution).update();
	}

	@Test
	@DisplayName("승인된 기억만 범위에 맞는 대상에게 검색된다")
	void searchesActiveByAudience() {
		UUID project = UUID.randomUUID();
		UUID machine = UUID.randomUUID();
		MemoryView g = active(global("mem-search-global"));
		MemoryView p = active(new MemoryDraft("mem-search-project", "프로젝트 규칙", "PROJECT", project.toString().toUpperCase()));
		MemoryView t = active(new MemoryDraft("mem-search-tool", "도구 규칙", "TOOL", "Codex"));
		MemoryView otherProject = active(new MemoryDraft("mem-search-other", "다른 프로젝트", "PROJECT", UUID.randomUUID().toString()));

		var audience = new MemoryAudience(null, project, machine, "codex");

		assertThat(service.search(audience, "mem-search")).extracting(MemoryView::id)
			.containsExactlyInAnyOrder(g.id(), p.id(), t.id())
			.doesNotContain(otherProject.id());
		assertThat(service.search(audience, "MEM-SEARCH-TOOL")).extracting(MemoryView::id).containsExactly(t.id());
		assertThat(service.search(audience, "%")).isEmpty();
		assertThat(service.search(new MemoryAudience(null, null, null, null), "mem-search")).extracting(MemoryView::id)
			.containsExactly(g.id());
	}

	@Test
	@DisplayName("상태 전이를 지키고 정지된 기억은 검색에서 빠진다")
	void enforcesTransitions() {
		MemoryView m = active(global("mem-transition"));
		var audience = new MemoryAudience(null, null, null, null);
		assertThat(service.search(audience, "mem-transition")).hasSize(1);

		assertThatThrownBy(() -> service.change(m.id(), m.version(), "APPROVE", null))
			.isInstanceOf(IllegalArgumentException.class);
		MemoryView suspended = service.change(m.id(), m.version(), "SUSPEND", null);
		assertThat(suspended.status()).isEqualTo("SUSPENDED");
		assertThat(service.search(audience, "mem-transition")).isEmpty();
		assertThatThrownBy(() -> service.change(m.id(), suspended.version(), "REJECT", null))
			.isInstanceOf(IllegalArgumentException.class);
		MemoryView resumed = service.change(m.id(), suspended.version(), "RESUME", null);
		MemoryView archived = service.change(m.id(), resumed.version(), "ARCHIVE", null);

		assertThat(archived.status()).isEqualTo("ARCHIVED");
		assertThatThrownBy(() -> service.change(m.id(), archived.version(), "RESUME", null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.change(m.id(), archived.version(), "EDIT", global("again")))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.change(m.id(), archived.version(), "UNKNOWN", null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.change(UUID.randomUUID(), 1, "APPROVE", null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("수정하면 다시 승인을 받아야 하고 모든 변경이 이력에 남는다")
	void editRequiresReapprovalAndKeepsHistory() {
		MemoryView m = active(global("mem-edit-before"));

		MemoryView edited = service.change(m.id(), m.version(), "EDIT", global("mem-edit-after"));

		assertThat(edited.status()).isEqualTo("CANDIDATE");
		assertThat(edited.title()).isEqualTo("mem-edit-after");
		assertThat(service.search(new MemoryAudience(null, null, null, null), "mem-edit")).isEmpty();
		assertThatThrownBy(() -> service.change(m.id(), edited.version(), "APPROVE", global("x")))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.change(m.id(), edited.version(), "EDIT", null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(jdbc.sql("SELECT action || ':' || title FROM memory.revision WHERE memory_id = :id ORDER BY version")
			.param("id", m.id()).query(String.class).list())
			.containsExactly("PROPOSE:mem-edit-before", "APPROVE:mem-edit-before", "EDIT:mem-edit-after");
	}

	@Test
	@DisplayName("오래된 버전으로 변경하면 충돌로 거부한다")
	void rejectsStaleVersion() {
		MemoryView m = service.propose(global("mem-stale"), List.of());
		service.change(m.id(), m.version(), "APPROVE", null);

		assertThatThrownBy(() -> service.change(m.id(), m.version(), "REJECT", null))
			.isInstanceOf(ConcurrentModificationException.class);
	}

	@Test
	@DisplayName("새 권한은 명시적으로 부여한 에이전트만 갖는다")
	void permissionsAreExplicit() {
		assertThat(Permission.MEMORY_READ.getValue()).isEqualTo("memory:read");
		assertThat(Permission.MEMORY_OBSERVE.getValue()).isEqualTo("memory:observe");
		assertThat(Permission.from("memory:read")).contains(Permission.MEMORY_READ);
		assertThat(jdbc.sql("SELECT count(*) FROM agent.permission WHERE permission IN ('memory:read', 'memory:observe')")
			.query(Long.class).single()).isZero();
		assertThat(Set.of(Permission.values())).contains(Permission.MEMORY_READ, Permission.MEMORY_OBSERVE);
	}
}
