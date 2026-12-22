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
	@Autowired ProposalService proposals;
	@Autowired JdbcClient jdbc;

	private static MemoryDraft global(String title) {
		return new MemoryDraft(title, "항상 한국어로 답한다", "GLOBAL", null);
	}

	private UUID experience(String observation) {
		return service.observe(new ExperienceView(null, "PREFERENCE", "문서 작성", observation, null, null, null, null));
	}

	private MemoryView active(MemoryDraft draft) {
		ProposalView p = proposals.propose(draft, List.of(), false);
		proposals.decide(p.id(), p.version(), "APPROVE");
		return service.list().stream().filter(m -> m.title().equals(draft.title())).findFirst().orElseThrow();
	}

	private UUID project() {
		UUID id = UUID.randomUUID();
		jdbc.sql("INSERT INTO project.project (id, name) VALUES (:id, '테스트')").param("id", id).update();
		return id;
	}

	private UUID machine() {
		UUID id = UUID.randomUUID();
		jdbc.sql("INSERT INTO agent.machine (id, name) VALUES (:id, :name)")
			.param("id", id).param("name", id.toString()).update();
		return id;
	}

	@Test
	@DisplayName("제안한 기억은 근거와 함께 대기 제안으로 저장되고 승인 전에는 검색되지 않는다")
	void proposesPendingWithEvidence() {
		UUID e = experience("한국어 선호");

		ProposalView p = proposals.propose(global("mem-propose-lang"), List.of(e, e), false);

		assertThat(p.status()).isEqualTo("PENDING");
		assertThat(p.action()).isEqualTo("CREATE");
		assertThat(p.version()).isEqualTo(1);
		assertThat(p.evidence()).extracting(ExperienceView::id).containsExactly(e);
		assertThat(service.search(new MemoryAudience(null, null, null), "mem-propose-lang")).isEmpty();
		assertThat(service.list()).extracting(MemoryView::title).doesNotContain("mem-propose-lang");

		proposals.decide(p.id(), p.version(), "APPROVE");

		MemoryView m = service.list().stream().filter(x -> x.title().equals("mem-propose-lang")).findFirst().orElseThrow();
		assertThat(m.status()).isEqualTo("ACTIVE");
		assertThat(service.evidence(m.id())).extracting(ExperienceView::id).containsExactly(e);
	}

	@Test
	@DisplayName("없는 근거 id나 잘못된 입력은 거부한다")
	void rejectsInvalidInput() {
		assertThatThrownBy(() -> proposals.propose(global("t"), List.of(UUID.randomUUID()), false))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> proposals.propose(new MemoryDraft("t", "c", "GLOBAL", "x"), List.of(), false))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> proposals.propose(new MemoryDraft("t", "c", "PROJECT", "not-uuid"), List.of(), false))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> proposals.propose(new MemoryDraft("t", "c", "OTHER", null), List.of(), false))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> proposals.propose(new MemoryDraft("t".repeat(201), "c", "GLOBAL", null), List.of(), false))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> proposals.propose(new MemoryDraft("t", "c".repeat(4001), "GLOBAL", null), List.of(), false))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.observe(new ExperienceView(null, "BAD", "c", "o", null, null, null, null)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("자격 증명이 든 기억은 거부하고 경험은 가려서 저장한다")
	void handlesCredentials() {
		assertThatThrownBy(() -> proposals.propose(new MemoryDraft("t", "api_key=abcd1234", "GLOBAL", null), List.of(), false))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> proposals.propose(new MemoryDraft("t", "Bearer abcdefghijklmnop1234", "GLOBAL", null), List.of(), false))
			.isInstanceOf(IllegalArgumentException.class);

		UUID e = service.observe(new ExperienceView(null, "FAILURE", "배포", "password: hunter2 로 실패", null,
			null, null, null));

		assertThat(service.experiences()).filteredOn(x -> x.id().equals(e)).singleElement()
			.satisfies(x -> assertThat(x.observation()).doesNotContain("hunter2").contains("[REDACTED]"));
	}

	@Test
	@DisplayName("경험 목록은 저장된 상태와 사유를 제공한다")
	void marksProcessedExperiences() {
		UUID untouched = experience("미분석");
		UUID excluded = experience("제외");
		UUID linked = experience("근거");
		jdbc.sql("UPDATE memory.experience SET status = 'EXCLUDED', reason = '일회성' WHERE id = :id")
			.param("id", excluded).update();
		proposals.propose(global("mem-processed"), List.of(linked), false);

		assertThat(service.experiences()).filteredOn(x -> Set.of(untouched, excluded, linked).contains(x.id()))
			.extracting(ExperienceListItem::id, ExperienceListItem::status, ExperienceListItem::reason)
			.containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(untouched, "PENDING", null),
				org.assertj.core.groups.Tuple.tuple(excluded, "EXCLUDED", "일회성"), org.assertj.core.groups.Tuple.tuple(linked, "PENDING", null));
	}

	@Test
	@DisplayName("승인된 기억만 범위에 맞는 대상에게 검색된다")
	void searchesActiveByAudience() {
		UUID project = project();
		UUID machine = machine();
		MemoryView g = active(global("mem-search-global"));
		MemoryView p = active(new MemoryDraft("mem-search-project", "프로젝트 규칙", "PROJECT", project.toString().toUpperCase()));
		MemoryView otherProject = active(new MemoryDraft("mem-search-other", "다른 프로젝트", "PROJECT", project().toString()));

		var audience = new MemoryAudience(null, project, machine);

		assertThat(service.search(audience, "mem-search")).extracting(MemoryView::id)
			.containsExactlyInAnyOrder(g.id(), p.id())
			.doesNotContain(otherProject.id());
		assertThat(service.search(audience, "%")).isEmpty();
		assertThat(service.search(new MemoryAudience(null, null, null), "mem-search")).extracting(MemoryView::id)
			.containsExactly(g.id());
	}

	@Test
	@DisplayName("같은 제목이어도 모두 돌려주되 PROJECT, MACHINE, GLOBAL 순으로 정렬한다")
	void ordersByScopeWithoutDroppingRules() {
		UUID project = project();
		UUID machine = machine();
		MemoryView g = active(new MemoryDraft("conf lang", "전역", "GLOBAL", null));
		MemoryView m = active(new MemoryDraft("conf lang 2", "기기", "MACHINE", machine.toString()));
		MemoryView p = active(new MemoryDraft("conf lang", "프로젝트", "PROJECT", project.toString()));

		assertThat(service.search(new MemoryAudience(null, project, machine), "conf")).extracting(MemoryView::id)
			.containsExactly(p.id(), m.id(), g.id());
	}

	@Test
	@DisplayName("프로젝트 규칙이 20건을 넘어도 전역 규칙과 함께 잘리지 않고 범위 순으로 돌려준다")
	void doesNotTruncateAtTwenty() {
		UUID project = project();
		MemoryView g = active(new MemoryDraft("mem-many global", "전역", "GLOBAL", null));
		List<UUID> ids = new java.util.ArrayList<>();
		for (int i = 0; i < 25; i++) {
			ids.add(active(new MemoryDraft("mem-many " + i, "프로젝트", "PROJECT", project.toString())).id());
		}

		var result = service.search(new MemoryAudience(null, project, null), "mem-many");

		assertThat(result).hasSize(26);
		assertThat(result.get(25).id()).isEqualTo(g.id());
		assertThat(result.subList(0, 25)).extracting(MemoryView::id).containsExactlyInAnyOrderElementsOf(ids);
	}

	@Test
	@DisplayName("상태 전이를 지키고 정지된 기억은 검색에서 빠진다")
	void enforcesTransitions() {
		MemoryView m = active(global("mem-transition"));
		var audience = new MemoryAudience(null, null, null);
		assertThat(service.search(audience, "mem-transition")).hasSize(1);

		assertThatThrownBy(() -> service.change(m.id(), m.version(), "APPROVE", null))
			.isInstanceOf(IllegalArgumentException.class);
		MemoryView suspended = service.change(m.id(), m.version(), "SUSPEND", null);
		assertThat(suspended.status()).isEqualTo("SUSPENDED");
		assertThat(service.search(audience, "mem-transition")).isEmpty();
		assertThatThrownBy(() -> service.change(m.id(), suspended.version(), "BOGUS", null))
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
	@DisplayName("수정하면 상태는 그대로이고 version이 오르며 모든 변경이 이력에 남는다")
	void editKeepsStatusAndHistory() {
		MemoryView m = active(global("mem-edit-before"));

		MemoryView edited = service.change(m.id(), m.version(), "EDIT", global("mem-edit-after"));

		assertThat(edited.status()).isEqualTo("ACTIVE");
		assertThat(edited.version()).isEqualTo(m.version() + 1);
		assertThat(service.search(new MemoryAudience(null, null, null), "mem-edit-after")).hasSize(1);
		assertThatThrownBy(() -> service.change(m.id(), edited.version(), "EDIT", null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(jdbc.sql("SELECT action || ':' || title FROM memory.revision WHERE memory_id = :id ORDER BY version")
			.param("id", m.id()).query(String.class).list())
			.containsExactly("CREATE:mem-edit-before", "EDIT:mem-edit-after");
	}

	@Test
	@DisplayName("오래된 버전으로 변경하면 충돌로 거부한다")
	void rejectsStaleVersion() {
		MemoryView m = active(global("mem-stale"));
		service.change(m.id(), m.version(), "SUSPEND", null);

		assertThatThrownBy(() -> service.change(m.id(), m.version(), "ARCHIVE", null))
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
