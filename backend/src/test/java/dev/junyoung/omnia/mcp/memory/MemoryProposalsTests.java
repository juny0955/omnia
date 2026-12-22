package dev.junyoung.omnia.mcp.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ConcurrentModificationException;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.authentication.AuthenticatedAgent;
import dev.junyoung.omnia.mcp.internal.memory.MemoryAudienceResolver;
import dev.junyoung.omnia.mcp.internal.memory.MemoryProposals;
import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MemoryAudience;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.ProposalDetail;
import dev.junyoung.omnia.memory.ProposalEvent;
import dev.junyoung.omnia.memory.ProposalService;
import dev.junyoung.omnia.memory.SourceRef;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.memory.ProposalView;

@DisplayName("메모리 제안 MCP 접근")
class MemoryProposalsTests {

	UUID agentId = UUID.randomUUID();
	UUID projectId = UUID.randomUUID();
	UUID machineId = UUID.randomUUID();
	AuthenticatedAgent caller = new AuthenticatedAgent(agentId, EnumSet.of(Permission.MEMORY_READ,
		Permission.MEMORY_REVIEW, Permission.PROJECT_READ));
	ProposalService service = mock(ProposalService.class);
	MemoryAudienceResolver resolver = mock(MemoryAudienceResolver.class);
	MemoryProposals proposals = new MemoryProposals(service, resolver, mock(MemoryService.class));

	@BeforeEach
	void setUp() {
		when(resolver.resolve(any(), eq(projectId), eq(null)))
			.thenReturn(new MemoryAudience(agentId, projectId, machineId));
	}

	ProposalView view(String scope, String scopeKey, String action, int version, List<ExperienceView> evidence) {
		return new ProposalView(UUID.randomUUID(), null, "제목", "본문", scope, scopeKey, "PENDING", version, "사유", null,
			action, evidence);
	}

	ProposalView stubbed(ProposalView v) {
		when(service.get(v.id())).thenReturn(v);
		when(service.detail(v.id())).thenReturn(new ProposalDetail(v, List.of(), List.of(), List.of(), null, null));
		return v;
	}

	ExperienceView experience(UUID project) {
		return new ExperienceView(UUID.randomUUID(), "FAILURE", "맥락", "관찰", null, project, null, agentId);
	}

	@Test
	@DisplayName("범위 밖 제안과 유지보수 제안은 목록에서 빠진다")
	void listFiltersScopes() {
		var global = stubbed(view("GLOBAL", null, "CREATE", 1, List.of()));
		var mine = stubbed(view("PROJECT", projectId.toString(), "CREATE", 1, List.of()));
		var otherProject = view("PROJECT", UUID.randomUUID().toString(), "CREATE", 1, List.of());
		var maintenance = view("GLOBAL", null, "MERGE", 1, List.of());
		when(service.pending()).thenReturn(List.of(global, mine, otherProject, maintenance));

		assertThat(proposals.list(caller, projectId).proposals()).extracting("id")
			.containsExactly(global.id(), mine.id());
	}

	@Test
	@DisplayName("memory:review 권한이 없으면 거부한다")
	void requiresReviewPermission() {
		var reader = new AuthenticatedAgent(agentId, EnumSet.of(Permission.MEMORY_READ, Permission.PROJECT_READ));

		assertThatThrownBy(() -> proposals.list(reader, projectId)).isInstanceOf(AccessDeniedException.class);
	}

	@Test
	@DisplayName("근거는 호출한 프로젝트의 경험만 돌려준다")
	void evidenceIsFiltered() {
		var own = experience(projectId);
		var foreign = experience(UUID.randomUUID());
		var proposal = stubbed(view("GLOBAL", null, "CREATE", 1, List.of(own, foreign)));

		assertThat(proposals.get(caller, projectId, proposal.id()).evidence()).containsExactly(own);
	}

	@Test
	@DisplayName("보이지 않는 제안은 존재 여부를 알 수 없게 거부한다")
	void hiddenProposalIsNotFound() {
		var other = view("PROJECT", UUID.randomUUID().toString(), "CREATE", 1, List.of());
		when(service.get(other.id())).thenReturn(other);

		assertThatThrownBy(() -> proposals.get(caller, projectId, other.id()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> proposals.revise(caller, projectId, other.id(), 1, "t", "c"))
			.isInstanceOf(IllegalArgumentException.class);
		verify(service, never()).revise(any(), anyInt(), any(), any());
	}

	@Test
	@DisplayName("수정안은 원래 범위를 유지하고 오래된 version은 거부한다")
	void reviseKeepsScope() {
		var proposal = stubbed(view("PROJECT", projectId.toString(), "CREATE", 2, List.of()));
		when(service.revise(any(), anyInt(), any(), any())).thenReturn(proposal);

		proposals.revise(caller, projectId, proposal.id(), 2, "새 제목", "새 본문");

		verify(service).revise(proposal.id(), 2, new MemoryDraft("새 제목", "새 본문", "PROJECT", projectId.toString()), agentId);
		assertThatThrownBy(() -> proposals.revise(caller, projectId, proposal.id(), 1, "t", "c"))
			.isInstanceOf(ConcurrentModificationException.class);
	}

	@Test
	@DisplayName("이미 안내한 같은 version은 새 건수에서 빠지고 version이 바뀌면 다시 센다")
	void noticeSuppressesRepeats() {
		var first = view("GLOBAL", null, "CREATE", 1, List.of());
		when(service.pending()).thenReturn(List.of(first));

		assertThat(proposals.notice(caller, projectId).newCount()).isEqualTo(1);
		assertThat(proposals.notice(caller, projectId).newCount()).isZero();
		assertThat(proposals.notice(caller, projectId).pendingByType()).containsEntry("CREATE", 1);

		var revised = new ProposalView(first.id(), null, "제목", "본문", "GLOBAL", null, "PENDING", 2, "사유", null, "CREATE",
			List.of());
		var added = view("GLOBAL", null, "CREATE", 1, List.of());
		when(service.pending()).thenReturn(List.of(revised, added));

		var notice = proposals.notice(caller, projectId);
		assertThat(notice.newCount()).isEqualTo(2);
		assertThat(notice.pendingByType()).containsEntry("CREATE", 2);
	}

	@Test
	@DisplayName("범위 변경 EDIT는 원본과 새 범위를 모두 볼 수 있어야 보이고 대상 규칙·기준 버전·이력을 담는다")
	void scopeChangeNeedsBothScopes() {
		var global = new MemoryView(UUID.randomUUID(), "규칙", "본문", "GLOBAL", null, "ACTIVE", 4);
		var foreign = new MemoryView(UUID.randomUUID(), "규칙", "본문", "PROJECT", UUID.randomUUID().toString(), "ACTIVE", 4);
		var memoryService = mock(MemoryService.class);
		when(memoryService.list()).thenReturn(List.of(global, foreign));
		var subject = new MemoryProposals(service, resolver, memoryService);
		var visible = new ProposalView(UUID.randomUUID(), global.id(), "제목", "본문", "PROJECT", projectId.toString(), "PENDING", 1,
			"사유", null, "EDIT", List.of());
		var hidden = new ProposalView(UUID.randomUUID(), foreign.id(), "제목", "본문", "PROJECT", projectId.toString(), "PENDING", 1,
			"사유", null, "EDIT", List.of());
		var event = new ProposalEvent(1, "PROPOSED", "ADMIN", "사유", null);
		when(service.pending()).thenReturn(List.of(visible, hidden));
		when(service.get(visible.id())).thenReturn(visible);
		when(service.detail(visible.id())).thenReturn(new ProposalDetail(visible, List.of(), List.of(new SourceRef(global.id(), 4)), List.of(event), null, null));
		when(service.detail(hidden.id())).thenReturn(new ProposalDetail(hidden, List.of(), List.of(new SourceRef(foreign.id(), 4)), List.of(), null, null));

		assertThat(subject.list(caller, projectId).proposals()).extracting("id").containsExactly(visible.id());
		var result = subject.get(caller, projectId, visible.id());
		assertThat(result.memoryId()).isEqualTo(global.id());
		assertThat(result.baseVersion()).isEqualTo(4);
		assertThat(result.history()).containsExactly(event);
		assertThat(subject.notice(caller, projectId).pendingByType()).containsEntry("EDIT", 1);
	}

	@Test
	@DisplayName("권한이 없거나 대기 건이 없으면 안내하지 않는다")
	void noticeAbsent() {
		when(service.pending()).thenReturn(List.of(view("PROJECT", UUID.randomUUID().toString(), "CREATE", 1, List.of())));
		var reader = new AuthenticatedAgent(agentId, EnumSet.of(Permission.MEMORY_READ, Permission.PROJECT_READ));

		assertThat(proposals.notice(reader, projectId)).isNull();
		assertThat(proposals.notice(caller, projectId)).isNull();
	}
}
