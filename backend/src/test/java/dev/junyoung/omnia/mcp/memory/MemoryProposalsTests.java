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
import dev.junyoung.omnia.memory.ProposalService;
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
			.thenReturn(new MemoryAudience(agentId, projectId, machineId, null));
	}

	ProposalView view(String scope, String scopeKey, String action, int version, List<ExperienceView> evidence) {
		return new ProposalView(UUID.randomUUID(), "제목", "본문", scope, scopeKey, "CANDIDATE", version, "사유", null,
			action, evidence);
	}

	ExperienceView experience(UUID project) {
		return new ExperienceView(UUID.randomUUID(), "FAILURE", "맥락", "관찰", null, project, null, agentId);
	}

	@Test
	@DisplayName("범위 밖 제안과 유지보수 제안은 목록에서 빠진다")
	void listFiltersScopes() {
		var global = view("GLOBAL", null, "CREATE", 1, List.of());
		var mine = view("PROJECT", projectId.toString(), "CREATE", 1, List.of());
		var otherProject = view("PROJECT", UUID.randomUUID().toString(), "CREATE", 1, List.of());
		var tool = view("TOOL", "codex", "CREATE", 1, List.of());
		var maintenance = view("GLOBAL", null, "MERGE", 1, List.of());
		when(service.pending()).thenReturn(List.of(global, mine, otherProject, tool, maintenance));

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
		var proposal = view("GLOBAL", null, "CREATE", 1, List.of(own, foreign));
		when(service.get(proposal.id())).thenReturn(proposal);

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
		var proposal = view("PROJECT", projectId.toString(), "CREATE", 2, List.of());
		when(service.get(proposal.id())).thenReturn(proposal);
		when(service.revise(any(), anyInt(), any(), any())).thenReturn(proposal);

		proposals.revise(caller, projectId, proposal.id(), 2, "새 제목", "새 본문");

		verify(service).revise(proposal.id(), 2, new MemoryDraft("새 제목", "새 본문", "PROJECT", projectId.toString()), agentId);
		assertThatThrownBy(() -> proposals.revise(caller, projectId, proposal.id(), 1, "t", "c"))
			.isInstanceOf(ConcurrentModificationException.class);
	}

	@Test
	@DisplayName("승인·거절은 의사만 기록하고 확정하지 않는다")
	void intentOnly() {
		var proposal = view("GLOBAL", null, "CREATE", 1, List.of());
		when(service.get(proposal.id())).thenReturn(proposal);
		when(service.recordIntent(proposal.id(), 1, "APPROVE", agentId)).thenReturn(proposal);

		var result = proposals.intent(caller, projectId, proposal.id(), 1, "APPROVE");

		assertThat(result.finalized()).isFalse();
		assertThat(result.reviewUrl()).isEqualTo("/memory?proposal=" + proposal.id());
		verify(service, never()).decide(any(), anyInt(), any());
		assertThatThrownBy(() -> proposals.intent(caller, projectId, proposal.id(), 1, "ARCHIVE"))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("이미 안내한 같은 version은 새 건수에서 빠지고 version이 바뀌면 다시 센다")
	void noticeSuppressesRepeats() {
		var first = view("GLOBAL", null, "CREATE", 1, List.of());
		when(service.pending()).thenReturn(List.of(first));

		assertThat(proposals.notice(caller, projectId).newCount()).isEqualTo(1);
		assertThat(proposals.notice(caller, projectId).newCount()).isZero();
		assertThat(proposals.notice(caller, projectId).pendingByType()).containsEntry("CREATE", 1);

		var revised = new ProposalView(first.id(), "제목", "본문", "GLOBAL", null, "CANDIDATE", 2, "사유", null, "CREATE",
			List.of());
		var added = view("GLOBAL", null, "CREATE", 1, List.of());
		when(service.pending()).thenReturn(List.of(revised, added));

		var notice = proposals.notice(caller, projectId);
		assertThat(notice.newCount()).isEqualTo(2);
		assertThat(notice.pendingByType()).containsEntry("CREATE", 2);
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
