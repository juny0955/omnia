package dev.junyoung.omnia.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("기억 제안 검토")
class ProposalReviewTests {

	@Autowired MemoryService memory;
	@Autowired ProposalService proposals;
	@Autowired MaintenanceService maintenance;
	@Autowired JdbcClient jdbc;

	private UUID experience;

	@BeforeEach
	void observe() {
		experience = memory.observe(new ExperienceView(null, "CORRECTION", "작업 중", "worktree를 따로 쓴다", null, null, null, null));
	}

	private MemoryDraft draft(String title) {
		return new MemoryDraft(title, title + " 내용", "GLOBAL", null);
	}

	private MemoryView active(String title) {
		proposals.proposeAndApprove(draft(title), List.of(experience));
		return current(title);
	}

	private MemoryView current(String title) {
		return memory.list().stream().filter(m -> m.title().equals(title)).findFirst().orElseThrow();
	}

	private ProposalView propose(String action, MemoryView source, MemoryDraft output) {
		return maintenance.create(new MaintenanceRequest(action, "ADMIN", "정리", List.of(new SourceRef(source.id(), source.version())),
			output == null ? List.of() : List.of(output), List.of(experience)));
	}

	@Test
	@DisplayName("생성 제안을 승인하면 기억이 활성화되고 근거와 revision이 이어진다")
	void createApprovalActivatesMemory() {
		ProposalView p = proposals.propose(draft("규칙 A"), List.of(experience), false);

		assertThat(p.before()).isNull();
		assertThat(proposals.pending()).extracting(ProposalView::id).contains(p.id());
		proposals.decide(p.id(), p.version(), "APPROVE");

		MemoryView m = current("규칙 A");
		assertThat(m.status()).isEqualTo("ACTIVE");
		assertThat(m.version()).isEqualTo(1);
		assertThat(memory.evidence(m.id())).extracting(ExperienceView::id).containsExactly(experience);
		assertThat(proposals.pending()).extracting(ProposalView::id).doesNotContain(p.id());
		assertThat(proposals.get(p.id()).status()).isEqualTo("APPROVED");
		assertThat(jdbc.sql("SELECT proposal_id FROM memory.revision WHERE memory_id = :id AND version = 1")
			.param("id", m.id()).query(UUID.class).single()).isEqualTo(p.id());
		assertThat(jdbc.sql("SELECT user_authored FROM memory.proposal WHERE id = :id")
			.param("id", p.id()).query(Boolean.class).single()).isFalse();
	}

	@Test
	@DisplayName("수정 제안은 기준 version의 원문을 보여 주고 승인하면 version이 오른다")
	void editApprovalBumpsVersion() {
		MemoryView a = active("규칙");
		ProposalView p = propose("EDIT", a, draft("규칙 다듬음"));

		assertThat(p.before()).contains("규칙", "v1");
		assertThat(proposals.detail(p.id()).sources()).containsExactly(new SourceRef(a.id(), a.version()));
		assertThat(proposals.detail(p.id()).beforeScope()).isEqualTo(a.scope());
		assertThat(proposals.detail(p.id()).beforeScopeKey()).isEqualTo(a.scopeKey());
		proposals.decide(p.id(), p.version(), "APPROVE");

		MemoryView edited = current("규칙 다듬음");
		assertThat(edited.id()).isEqualTo(a.id());
		assertThat(edited.version()).isEqualTo(2);
		assertThat(edited.status()).isEqualTo("ACTIVE");
		assertThat(jdbc.sql("SELECT proposal_id FROM memory.revision WHERE memory_id = :id AND version = 2")
			.param("id", a.id()).query(UUID.class).single()).isEqualTo(p.id());
	}

	@Test
	@DisplayName("중지·재개·보관 제안을 승인하면 상태가 바뀐다")
	void statusProposals() {
		MemoryView a = active("규칙");
		ProposalView suspend = propose("SUSPEND", a, null);
		proposals.decide(suspend.id(), suspend.version(), "APPROVE");
		MemoryView suspended = current("규칙");
		assertThat(suspended.status()).isEqualTo("SUSPENDED");

		ProposalView resume = propose("RESUME", suspended, null);
		proposals.decide(resume.id(), resume.version(), "APPROVE");
		MemoryView resumed = current("규칙");
		assertThat(resumed.status()).isEqualTo("ACTIVE");

		ProposalView archive = propose("ARCHIVE", resumed, null);
		proposals.decide(archive.id(), archive.version(), "APPROVE");
		assertThat(current("규칙").status()).isEqualTo("ARCHIVED");
	}

	@Test
	@DisplayName("거절하면 기억은 그대로다")
	void rejectKeepsMemory() {
		MemoryView a = active("규칙");
		ProposalView p = propose("ARCHIVE", a, null);

		proposals.decide(p.id(), p.version(), "REJECT");

		assertThat(current("규칙")).isEqualTo(a);
		assertThat(proposals.get(p.id()).status()).isEqualTo("REJECTED");
	}

	@Test
	@DisplayName("승인 전에 기억이 바뀌면 적용하지 않는다")
	void staleBaseVersionIsNotApplied() {
		MemoryView a = active("규칙");
		ProposalView p = propose("ARCHIVE", a, null);
		memory.change(a.id(), a.version(), "SUSPEND", null);

		assertThatThrownBy(() -> proposals.decide(p.id(), p.version(), "APPROVE"))
			.isInstanceOf(ConcurrentModificationException.class);
		assertThat(current("규칙").status()).isEqualTo("SUSPENDED");
		assertThat(proposals.get(p.id()).status()).isEqualTo("PENDING");
	}

	@Test
	@DisplayName("같은 제안을 두 번 처리할 수 없다")
	void doubleDecision() {
		MemoryView a = active("규칙");
		ProposalView p = propose("ARCHIVE", a, null);
		proposals.decide(p.id(), p.version(), "APPROVE");

		assertThatThrownBy(() -> proposals.decide(p.id(), p.version(), "APPROVE"))
			.isInstanceOf(ConcurrentModificationException.class);
		assertThatThrownBy(() -> proposals.decide(p.id(), p.version(), "REJECT"))
			.isInstanceOf(ConcurrentModificationException.class);
	}

	@Test
	@DisplayName("수정하면 이전 버전의 승인은 무효가 된다")
	void revisionInvalidatesApproval() {
		MemoryView a = active("규칙");
		ProposalView p = propose("EDIT", a, draft("규칙 다듬음"));

		ProposalView revised = proposals.revise(p.id(), p.version(), draft("규칙 다시 다듬음"));

		assertThat(revised.version()).isEqualTo(p.version() + 1);
		assertThatThrownBy(() -> proposals.decide(p.id(), p.version(), "APPROVE"))
			.isInstanceOf(ConcurrentModificationException.class);
		proposals.decide(p.id(), revised.version(), "APPROVE");
		assertThat(current("규칙 다시 다듬음").status()).isEqualTo("ACTIVE");
	}

	@Test
	@DisplayName("생성 제안도 수정할 수 있고 상태 제안은 수정할 수 없다")
	void reviseOnlyDraftProposals() {
		ProposalView c = proposals.propose(draft("후보"), List.of(experience), false);
		ProposalView revised = proposals.revise(c.id(), c.version(), draft("후보 수정"));
		assertThat(revised.title()).isEqualTo("후보 수정");
		assertThat(proposals.revise(c.id(), revised.version(), draft("후보 또 수정"), UUID.randomUUID()).version()).isEqualTo(3);

		ProposalView s = propose("SUSPEND", active("규칙"), null);
		assertThatThrownBy(() -> proposals.revise(s.id(), s.version(), draft("x")))
			.isInstanceOf(IllegalArgumentException.class);
		MemoryView e = active("규칙 둘");
		ProposalView edit = propose("EDIT", e, draft("규칙 둘 수정"));
		assertThatThrownBy(() -> proposals.revise(edit.id(), edit.version(), draft("x"), UUID.randomUUID()))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("범위 변경은 승인 후에만 검색과 이력에 반영된다")
	void scopeChangeIsAppliedOnApproval() {
		MemoryView a = active("규칙");
		UUID project = UUID.randomUUID();
		jdbc.sql("INSERT INTO project.project (id, name) VALUES (:id, '테스트')").param("id", project).update();
		MemoryDraft target = new MemoryDraft("규칙", "내용", "PROJECT", project.toString());
		ProposalView p = propose("EDIT", a, target);
		var oldAudience = new MemoryAudience(null, null, null);
		var newAudience = new MemoryAudience(null, project, null);
		assertThat(memory.search(oldAudience, "규칙")).contains(a);
		assertThat(current("규칙")).isEqualTo(a);
		ProposalView revised = proposals.revise(p.id(), p.version(), draft("규칙"));
		revised = proposals.revise(p.id(), revised.version(), target);
		proposals.decide(p.id(), revised.version(), "APPROVE");
		assertThat(memory.search(oldAudience, "규칙")).isEmpty();
		assertThat(memory.search(newAudience, "규칙")).singleElement().satisfies(m -> {
			assertThat(m.id()).isEqualTo(a.id());
			assertThat(m.scope()).isEqualTo("PROJECT");
			assertThat(m.scopeKey()).isEqualTo(project.toString());
		});
		assertThat(jdbc.sql("SELECT scope || ':' || scope_key FROM memory.revision WHERE memory_id = :id AND version = 2")
			.param("id", a.id()).query(String.class).single()).isEqualTo("PROJECT:" + project);
	}

	@Test
	@DisplayName("없는 범위 대상과 잘못된 범위 키는 제안과 수정에서 거부한다")
	void rejectsInvalidScopeTargets() {
		MemoryView a = active("규칙");
		for (MemoryDraft invalid : List.of(new MemoryDraft("t", "c", "GLOBAL", "x"),
			new MemoryDraft("t", "c", "PROJECT", UUID.randomUUID().toString()),
			new MemoryDraft("t", "c", "MACHINE", UUID.randomUUID().toString()),
			new MemoryDraft("t", "c", "MACHINE", "bad"))) {
			assertThatThrownBy(() -> propose("EDIT", a, invalid)).isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> proposals.propose(invalid, List.of(), false)).isInstanceOf(IllegalArgumentException.class);
		}
		ProposalView p = propose("EDIT", a, draft("규칙"));
		assertThatThrownBy(() -> proposals.revise(p.id(), p.version(),
			new MemoryDraft("t", "c", "PROJECT", UUID.randomUUID().toString())))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("범위 변경 제안을 거절하거나 기준 버전이 바뀌면 적용하지 않는다")
	void scopeChangeRejectAndConflict() {
		MemoryView a = active("규칙");
		UUID machine = UUID.randomUUID();
		jdbc.sql("INSERT INTO agent.machine (id, name) VALUES (:id, :name)")
			.param("id", machine).param("name", machine.toString()).update();
		MemoryDraft target = new MemoryDraft("규칙", "내용", "MACHINE", machine.toString());
		ProposalView rejected = propose("EDIT", a, target);
		proposals.decide(rejected.id(), rejected.version(), "REJECT");
		assertThat(current("규칙")).isEqualTo(a);
		ProposalView stale = propose("EDIT", a, target);
		MemoryView changed = memory.change(a.id(), a.version(), "EDIT", draft("규칙"));
		assertThatThrownBy(() -> proposals.decide(stale.id(), stale.version(), "APPROVE"))
			.isInstanceOf(ConcurrentModificationException.class);
		assertThat(current("규칙")).isEqualTo(changed);
		assertThat(proposals.get(stale.id()).status()).isEqualTo("PENDING");
	}

	@Test
	@DisplayName("기억 상태와 맞지 않는 제안은 만들 수 없다")
	void invalidTargetStatus() {
		MemoryView a = active("규칙");

		assertThatThrownBy(() -> propose("RESUME", a, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> propose("EDIT", a, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> propose("MERGE", a, draft("합"))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("검토 중인 기억으로 다른 제안을 만들 수 없다")
	void noDuplicatePending() {
		MemoryView a = active("규칙");
		propose("ARCHIVE", a, null);

		assertThatThrownBy(() -> propose("SUSPEND", a, null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("없는 제안은 찾을 수 없다")
	void unknownProposal() {
		assertThatThrownBy(() -> proposals.get(UUID.randomUUID())).isInstanceOf(ProposalNotFoundException.class);
		assertThatThrownBy(() -> proposals.decide(UUID.randomUUID(), 1, "APPROVE"))
			.isInstanceOf(ProposalNotFoundException.class);
	}

	@Test
	@DisplayName("사용자가 직접 쓴 생성 제안은 만들면서 승인되고 user_authored로 남는다")
	void userAuthoredCreateIsApprovedAtOnce() {
		ProposalView p = proposals.proposeAndApprove(draft("직접 작성"), List.of(experience));

		MemoryView m = current("직접 작성");
		assertThat(p.status()).isEqualTo("APPROVED");
		assertThat(p.memoryId()).isEqualTo(m.id());
		assertThat(proposals.pending()).extracting(ProposalView::id).doesNotContain(p.id());
		assertThat(jdbc.sql("SELECT user_authored FROM memory.proposal WHERE id = :id")
			.param("id", p.id()).query(Boolean.class).single()).isTrue();
		assertThat(proposals.detail(p.id()).history()).extracting(ProposalEvent::event)
			.containsExactly("PROPOSED", "APPROVED", "APPLIED");
	}

	@Test
	@DisplayName("사용자가 직접 쓴 수정·중지·재개·보관은 즉시 적용되고 ADMIN 제안만 허용한다")
	void userAuthoredMaintenanceAppliesAtOnce() {
		MemoryView a = active("규칙");
		ProposalView edit = approveNow("EDIT", a, draft("규칙 수정"));
		assertThat(edit.status()).isEqualTo("APPROVED");
		MemoryView edited = current("규칙 수정");
		assertThat(edited.version()).isEqualTo(2);

		approveNow("SUSPEND", edited, null);
		MemoryView suspended = current("규칙 수정");
		assertThat(suspended.status()).isEqualTo("SUSPENDED");
		approveNow("RESUME", suspended, null);
		MemoryView resumed = current("규칙 수정");
		assertThat(resumed.status()).isEqualTo("ACTIVE");
		approveNow("ARCHIVE", resumed, null);
		assertThat(current("규칙 수정")).extracting(MemoryView::status, MemoryView::version).containsExactly("ARCHIVED", 5);

		assertThatThrownBy(() -> maintenance.createAndApprove(new MaintenanceRequest("ARCHIVE", "ANALYZER", "정리",
			List.of(new SourceRef(a.id(), 5)), List.of(), List.of()))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("즉시 승인도 오래된 version이면 거부하고 아무것도 남기지 않는다")
	void userAuthoredStaleVersionIsRejected() {
		MemoryView a = active("규칙");
		memory.change(a.id(), a.version(), "SUSPEND", null);

		assertThatThrownBy(() -> approveNow("ARCHIVE", a, null)).isInstanceOf(ConcurrentModificationException.class);
		assertThat(current("규칙").status()).isEqualTo("SUSPENDED");
		assertThat(proposals.pending()).isEmpty();
	}

	@Test
	@DisplayName("제안 이력은 제안·결정·적용 순서로 나온다")
	void historyFollowsProposalAndRevision() {
		MemoryView a = active("규칙");
		ProposalView p = propose("ARCHIVE", a, null);
		assertThat(proposals.detail(p.id()).history()).extracting(ProposalEvent::event).containsExactly("PROPOSED");

		proposals.decide(p.id(), p.version(), "APPROVE");

		assertThat(proposals.detail(p.id()).history())
			.extracting(ProposalEvent::event, ProposalEvent::version, ProposalEvent::note)
			.containsExactly(org.assertj.core.groups.Tuple.tuple("PROPOSED", 1, "정리"),
				org.assertj.core.groups.Tuple.tuple("APPROVED", 1, null),
				org.assertj.core.groups.Tuple.tuple("APPLIED", 2, "ARCHIVE"));
		ProposalView rejected = propose("SUSPEND", active("규칙 둘"), null);
		proposals.decide(rejected.id(), rejected.version(), "REJECT");
		assertThat(proposals.detail(rejected.id()).history()).extracting(ProposalEvent::event)
			.containsExactly("PROPOSED", "REJECTED");
	}

	private ProposalView approveNow(String action, MemoryView source, MemoryDraft output) {
		return maintenance.createAndApprove(new MaintenanceRequest(action, "ADMIN", "직접", List.of(new SourceRef(source.id(), source.version())),
			output == null ? List.of() : List.of(output), List.of()));
	}
}
