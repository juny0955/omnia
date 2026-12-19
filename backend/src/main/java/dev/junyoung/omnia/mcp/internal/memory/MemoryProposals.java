package dev.junyoung.omnia.mcp.internal.memory;

import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.authentication.AuthenticatedAgent;
import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MemoryAudience;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.memory.ProposalNotFoundException;
import dev.junyoung.omnia.memory.ProposalService;
import dev.junyoung.omnia.memory.ProposalView;
import lombok.RequiredArgsConstructor;

/**
 * 에이전트에게 보여도 되는 메모리 제안만 걸러 다룬다. 에이전트는 CREATE 후보와 같은 범위의 유지보수 제안을 보고 CREATE 후보만 수정하며,
 * 승인·거절은 의사만 기록하고 확정은 관리자가 한다.
 */
@Component
@RequiredArgsConstructor
public class MemoryProposals {

	static final String CREATE = "CREATE";
	// SCOPE는 범위를 바꾸므로 에이전트에게 보이지 않는다.
	private static final Set<String> MAINTENANCE = Set.of("EDIT", "MERGE", "SPLIT", "SUSPEND", "ARCHIVE");
	private static final Set<String> INTENTS = Set.of("APPROVE", "REJECT");
	private static final Set<Permission> REQUIRED = Set.of(Permission.MEMORY_READ, Permission.MEMORY_REVIEW,
		Permission.PROJECT_READ);

	private final ProposalService proposals;
	private final MemoryAudienceResolver resolver;
	private final MemoryService memory;
	// 에이전트·프로젝트마다 안내한 제안 id와 version. 재시작하면 한 번 더 안내할 뿐이라 메모리에만 둔다.
	private final Map<AnnounceKey, Map<UUID, Integer>> announced = new ConcurrentHashMap<>();

	public ProposalListResult list(AuthenticatedAgent caller, UUID projectId) {
		MemoryAudience audience = audience(caller, projectId);
		return new ProposalListResult(visible(audience).stream().map(p -> result(p, List.of())).toList());
	}

	public ProposalResult get(AuthenticatedAgent caller, UUID projectId, UUID id) {
		MemoryAudience audience = audience(caller, projectId);
		return detail(audience, require(audience, id));
	}

	/** 원래 범위의 CANDIDATE 제목·본문만 고친다. version이 다르면 서버 쪽 검사까지 가지 않고 거부한다. */
	public ProposalResult revise(AuthenticatedAgent caller, UUID projectId, UUID id, int version, String title,
		String content) {
		MemoryAudience audience = audience(caller, projectId);
		ProposalView current = require(audience, id);
		if (!CREATE.equals(current.action()) || !"CANDIDATE".equals(current.status())) {
			throw new IllegalArgumentException("후보 상태의 제안만 수정할 수 있다.");
		}
		if (current.version() != version) {
			throw new ConcurrentModificationException("제안 version이 바뀌었다.");
		}
		// 범위는 원본 값을 그대로 쓴다. 갱신은 version 조건으로 서버에서 다시 검사한다.
		ProposalView revised = proposals.revise(id, version,
			new MemoryDraft(title, content, current.scope(), current.scopeKey()), caller.agentId());
		return detail(audience, revised);
	}

	/** 승인·거절 의사만 남긴다. 제안의 내용과 상태는 바뀌지 않는다. */
	public ProposalIntentResult intent(AuthenticatedAgent caller, UUID projectId, UUID id, int version, String action) {
		if (action == null || !INTENTS.contains(action)) {
			throw new IllegalArgumentException("action에 허용된 값은 APPROVE, REJECT이다.");
		}
		MemoryAudience audience = audience(caller, projectId);
		ProposalView current = require(audience, id);
		if (current.version() != version) {
			throw new ConcurrentModificationException("제안 version이 바뀌었다.");
		}
		ProposalView recorded = proposals.recordIntent(id, version, action, caller.agentId());
		return new ProposalIntentResult(detail(audience, recorded), action, false, reviewUrl(id));
	}

	/** 권한이나 프로젝트가 맞지 않으면 null이다. 이미 안내한 제안 version은 newCount에서 뺀다. */
	public ProposalNotice notice(AuthenticatedAgent caller, UUID projectId) {
		MemoryAudience audience;
		try {
			audience = audience(caller, projectId);
		} catch (RuntimeException e) {
			return null;
		}
		List<ProposalView> pending = visible(audience);
		var key = new AnnounceKey(caller.agentId(), projectId);
		if (pending.isEmpty()) {
			announced.remove(key);
			return null;
		}
		Map<String, Integer> counts = new HashMap<>();
		pending.forEach(p -> counts.merge(p.action(), 1, Integer::sum));
		Map<UUID, Integer> current = new HashMap<>();
		pending.forEach(p -> current.put(p.id(), p.version()));
		Map<UUID, Integer> before = announced.put(key, current);
		int fresh = (int) current.entrySet().stream()
			.filter(e -> before == null || !Objects.equals(before.get(e.getKey()), e.getValue())).count();
		return new ProposalNotice(counts, fresh);
	}

	private MemoryAudience audience(AuthenticatedAgent caller, UUID projectId) {
		if (!caller.permissions().containsAll(REQUIRED)) {
			throw new AccessDeniedException("memory:read, memory:review, project:read 권한이 필요하다");
		}
		return resolver.resolve(caller, projectId, null);
	}

	private List<ProposalView> visible(MemoryAudience audience) {
		Map<UUID, MemoryView> memories = memories();
		return proposals.pending().stream().filter(p -> isVisible(audience, p, memories)).toList();
	}

	private ProposalView require(MemoryAudience audience, UUID id) {
		ProposalView proposal;
		try {
			proposal = proposals.get(id);
		} catch (IllegalArgumentException | ProposalNotFoundException e) {
			proposal = null;
		}
		if (proposal == null || !isVisible(audience, proposal, memories())) {
			throw new IllegalArgumentException("제안을 찾을 수 없다. memory_proposal_list에서 id를 확인한다.");
		}
		return proposal;
	}

	// TOOL 범위는 서버가 아는 audience.tool과 같을 때만 보인다. 유지보수 제안은 원본이 모두 제안 시점 version의
	// ACTIVE이고 제안과 같은 범위일 때만 보여, 범위가 바뀐 원본의 내용이 새지 않게 한다.
	private boolean isVisible(MemoryAudience audience, ProposalView p, Map<UUID, MemoryView> memories) {
		if (p.scope() == null || !inScope(audience, p.scope(), p.scopeKey())) {
			return false;
		}
		if (CREATE.equals(p.action())) {
			return "CANDIDATE".equals(p.status());
		}
		if (!MAINTENANCE.contains(p.action()) || !"PENDING".equals(p.status())) {
			return false;
		}
		var sources = proposals.detail(p.id()).sources();
		return !sources.isEmpty() && sources.stream().allMatch(ref -> {
			MemoryView m = memories.get(ref.memoryId());
			return m != null && m.version() == ref.version() && "ACTIVE".equals(m.status())
				&& p.scope().equals(m.scope()) && Objects.equals(p.scopeKey(), m.scopeKey());
		});
	}

	private static boolean inScope(MemoryAudience audience, String scope, String scopeKey) {
		return switch (scope) {
			case "GLOBAL" -> scopeKey == null;
			case "PROJECT" -> audience.projectId() != null && audience.projectId().toString().equals(scopeKey);
			case "MACHINE" -> audience.machineId() != null && audience.machineId().toString().equals(scopeKey);
			case "TOOL" -> audience.tool() != null && audience.tool().equals(scopeKey);
			default -> false;
		};
	}

	private Map<UUID, MemoryView> memories() {
		return memory.list().stream().collect(Collectors.toMap(MemoryView::id, Function.identity()));
	}

	// GLOBAL 제안도 다른 프로젝트의 경험이 새지 않도록 호출한 프로젝트의 근거만 남긴다.
	private static ProposalResult detail(MemoryAudience audience, ProposalView p) {
		var evidence = p.evidence() == null ? List.<ExperienceView>of()
			: p.evidence().stream().filter(e -> audience.projectId().equals(e.projectId())).toList();
		return result(p, evidence);
	}

	private static ProposalResult result(ProposalView p, List<ExperienceView> evidence) {
		return new ProposalResult(p.id(), p.title(), p.content(), p.scope(), p.scopeKey(), p.status(), p.version(),
			p.action(), p.reason(), p.before(), evidence, reviewUrl(p.id()));
	}

	private record AnnounceKey(UUID agentId, UUID projectId) {
	}

	static String reviewUrl(UUID id) {
		return "/memory?proposal=" + id;
	}
}
