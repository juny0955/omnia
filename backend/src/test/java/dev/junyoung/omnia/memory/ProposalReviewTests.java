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

	private UUID experience;

	@BeforeEach
	void observe() {
		experience = memory.observe(new ExperienceView(null, "CORRECTION", "작업 중", "worktree를 따로 쓴다", null, null, null, null));
	}

	private MemoryDraft draft(String title, String scope, String key) {
		return new MemoryDraft(title, title + " 내용", scope, key);
	}

	private MemoryView active(String title) {
		MemoryView c = memory.propose(draft(title, "GLOBAL", null), List.of(experience));
		return memory.change(c.id(), c.version(), "APPROVE", null);
	}

	private ProposalView propose(String action, List<MemoryView> sources, List<MemoryDraft> outputs) {
		return maintenance.create(new MaintenanceRequest(action, "ADMIN", "중복 정리",
			sources.stream().map(s -> new SourceRef(s.id(), s.version())).toList(), outputs, List.of()));
	}

	private MemoryView current(UUID id) {
		return memory.list().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
	}

	@Test
	@DisplayName("병합을 승인하면 새 기억이 활성화되고 원본은 보관되며 근거가 이어진다")
	void mergeKeepsEvidence() {
		MemoryView a = active("규칙 A");
		MemoryView b = active("규칙 B");
		ProposalView p = propose("MERGE", List.of(a, b), List.of(draft("규칙 AB", "GLOBAL", null)));

		assertThat(p.before()).contains("규칙 A", "규칙 B");
		assertThat(p.evidence()).extracting(ExperienceView::id).containsExactly(experience);

		proposals.decide(p.id(), p.version(), "APPROVE");

		assertThat(current(a.id()).status()).isEqualTo("ARCHIVED");
		assertThat(current(b.id()).status()).isEqualTo("ARCHIVED");
		MemoryView merged = memory.list().stream().filter(m -> m.title().equals("규칙 AB")).findFirst().orElseThrow();
		assertThat(merged.status()).isEqualTo("ACTIVE");
		assertThat(memory.evidence(merged.id())).extracting(ExperienceView::id).containsExactly(experience);
		assertThat(proposals.detail(p.id()).history()).extracting(ProposalEvent::event)
			.containsExactly("CREATED", "APPROVED");
		assertThat(proposals.pending()).extracting(ProposalView::id).doesNotContain(p.id());
	}

	@Test
	@DisplayName("분리를 승인하면 산출물이 모두 만들어진다")
	void splitCreatesAll() {
		MemoryView a = active("큰 규칙");
		ProposalView p = propose("SPLIT", List.of(a), List.of(draft("작은 1", "GLOBAL", null), draft("작은 2", "GLOBAL", null)));

		assertThat(p.title()).isEqualTo("작은 1 외 1건");
		proposals.decide(p.id(), p.version(), "APPROVE");

		assertThat(memory.list()).filteredOn(m -> m.title().startsWith("작은")).hasSize(2)
			.allMatch(m -> m.status().equals("ACTIVE"));
		assertThat(current(a.id()).status()).isEqualTo("ARCHIVED");
	}

	@Test
	@DisplayName("거절하면 원본은 그대로다")
	void rejectKeepsSources() {
		MemoryView a = active("규칙");
		ProposalView p = propose("ARCHIVE", List.of(a), List.of());

		proposals.decide(p.id(), p.version(), "REJECT");

		assertThat(current(a.id())).isEqualTo(a);
	}

	@Test
	@DisplayName("승인 전에 원본이 바뀌면 적용하지 않는다")
	void staleSourceIsNotApplied() {
		MemoryView a = active("규칙");
		ProposalView p = propose("ARCHIVE", List.of(a), List.of());
		memory.change(a.id(), a.version(), "SUSPEND", null);

		assertThatThrownBy(() -> proposals.decide(p.id(), p.version(), "APPROVE"))
			.isInstanceOf(ConcurrentModificationException.class);
		assertThat(current(a.id()).status()).isEqualTo("SUSPENDED");
		assertThat(proposals.get(p.id()).status()).isEqualTo("PENDING");
	}

	@Test
	@DisplayName("같은 제안을 두 번 처리할 수 없다")
	void doubleDecision() {
		MemoryView a = active("규칙");
		ProposalView p = propose("ARCHIVE", List.of(a), List.of());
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
		ProposalView p = propose("EDIT", List.of(a), List.of(draft("규칙 다듬음", "GLOBAL", null)));

		ProposalView revised = proposals.revise(p.id(), p.version(), draft("규칙 다시 다듬음", "GLOBAL", null));

		assertThat(revised.version()).isEqualTo(p.version() + 1);
		assertThatThrownBy(() -> proposals.decide(p.id(), p.version(), "APPROVE"))
			.isInstanceOf(ConcurrentModificationException.class);
		proposals.decide(p.id(), revised.version(), "APPROVE");
		assertThat(current(a.id()).title()).isEqualTo("규칙 다시 다듬음");
		assertThat(current(a.id()).status()).isEqualTo("ACTIVE");
	}

	@Test
	@DisplayName("다중 산출물은 수정할 수 없다")
	void multiOutputCannotBeRevised() {
		MemoryView a = active("규칙");
		ProposalView p = propose("SPLIT", List.of(a), List.of(draft("1", "GLOBAL", null), draft("2", "GLOBAL", null)));

		assertThatThrownBy(() -> proposals.revise(p.id(), p.version(), draft("3", "GLOBAL", null)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("범위는 SCOPE 제안으로만 바꿀 수 있다")
	void scopeChangeNeedsScopeAction() {
		MemoryView a = active("규칙");
		UUID project = UUID.randomUUID();

		assertThatThrownBy(() -> propose("EDIT", List.of(a), List.of(draft("규칙", "PROJECT", project.toString()))))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> propose("SCOPE", List.of(a), List.of(draft("규칙", "GLOBAL", null))))
			.isInstanceOf(IllegalArgumentException.class);

		ProposalView p = propose("SCOPE", List.of(a), List.of(draft("규칙", "PROJECT", project.toString())));
		proposals.decide(p.id(), p.version(), "APPROVE");
		assertThat(current(a.id()).scope()).isEqualTo("PROJECT");
	}

	@Test
	@DisplayName("전역 외 범위는 빈 키를 거부한다")
	void scopedOutputRequiresKey() {
		MemoryView a = active("규칙");
		for (String scope : List.of("PROJECT", "MACHINE")) {
			assertThatThrownBy(() -> propose("SCOPE", List.of(a), List.of(draft("규칙", scope, ""))))
				.isInstanceOf(IllegalArgumentException.class);
		}
	}

	@Test
	@DisplayName("범위가 다르거나 활성이 아닌 원본은 병합할 수 없다")
	void invalidSources() {
		MemoryView a = active("규칙");
		MemoryView c = memory.propose(draft("후보", "GLOBAL", null), List.of(experience));
		MemoryView machine = memory.propose(draft("범위", "MACHINE", UUID.randomUUID().toString()), List.of(experience));
		MemoryView scoped = memory.change(machine.id(), machine.version(), "APPROVE", null);

		assertThatThrownBy(() -> propose("MERGE", List.of(a, c), List.of(draft("합", "GLOBAL", null))))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> propose("MERGE", List.of(a, scoped), List.of(draft("합", "GLOBAL", null))))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("검토 중인 원본으로 다른 제안을 만들 수 없다")
	void noDuplicatePending() {
		MemoryView a = active("규칙");
		propose("ARCHIVE", List.of(a), List.of());

		assertThatThrownBy(() -> propose("SUSPEND", List.of(a), List.of()))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("에이전트 의견은 이력에만 남고 상태와 버전은 그대로다")
	void intentIsNonBinding() {
		MemoryView a = active("규칙");
		ProposalView p = propose("ARCHIVE", List.of(a), List.of());

		ProposalView after = proposals.recordIntent(p.id(), p.version(), "APPROVE", UUID.randomUUID());

		assertThat(after.status()).isEqualTo("PENDING");
		assertThat(after.version()).isEqualTo(p.version());
		assertThat(current(a.id()).status()).isEqualTo("ACTIVE");
		assertThat(proposals.detail(p.id()).history()).extracting(ProposalEvent::event).contains("INTENT_APPROVE");
	}

	@Test
	@DisplayName("일반 후보도 같은 API로 보고 승인하며 오래된 버전은 거부된다")
	void ordinaryCandidate() {
		MemoryView c = memory.propose(draft("후보", "GLOBAL", null), List.of(experience));

		assertThat(proposals.pending()).filteredOn(v -> v.id().equals(c.id())).singleElement()
			.satisfies(v -> assertThat(v.action()).isEqualTo("CREATE"));
		ProposalView revised = proposals.revise(c.id(), c.version(), draft("후보 수정", "GLOBAL", null));
		assertThatThrownBy(() -> proposals.decide(c.id(), c.version(), "APPROVE"))
			.isInstanceOf(ConcurrentModificationException.class);

		proposals.decide(c.id(), revised.version(), "APPROVE");

		assertThat(current(c.id()).status()).isEqualTo("ACTIVE");
		assertThatThrownBy(() -> proposals.get(c.id())).isInstanceOf(ProposalNotFoundException.class);
	}
}
