package dev.junyoung.omnia.api.internal.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.api.internal.controller.dto.ProposalResponse;
import dev.junyoung.omnia.memory.ExperienceListItem;
import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MaintenanceRequest;
import dev.junyoung.omnia.memory.MaintenanceService;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.memory.ProposalService;
import dev.junyoung.omnia.memory.SourceRef;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/memory")
@RequiredArgsConstructor
class MemoryAdminController {

	private final MemoryService memory;
	private final ProposalService proposals;
	private final MaintenanceService maintenance;

	record ProposeRequest(MemoryDraft draft, List<UUID> experienceIds, Boolean approve) {
	}

	record ChangeRequest(int version, String action, MemoryDraft draft, String reason) {
	}

	@GetMapping
	List<MemoryView> list() {
		return memory.list();
	}

	@GetMapping("/experiences")
	List<ExperienceListItem> experiences() {
		return memory.experiences();
	}

	@GetMapping("/{id}/evidence")
	List<ExperienceView> evidence(@PathVariable UUID id) {
		return memory.evidence(id);
	}

	@PostMapping
	ProposalResponse propose(@RequestBody ProposeRequest request) {
		return ProposalResponse.from(Boolean.TRUE.equals(request.approve()) ? proposals.proposeAndApprove(request.draft(), request.experienceIds())
			: proposals.propose(request.draft(), request.experienceIds(), true));
	}

	@PostMapping("/{id}")
	ProposalResponse change(@PathVariable UUID id, @RequestBody ChangeRequest request) {
		String reason = request.reason() == null || request.reason().isBlank() ? "관리자 직접 변경" : request.reason();
		return ProposalResponse.from(maintenance.createAndApprove(new MaintenanceRequest(request.action(), "ADMIN", reason,
			List.of(new SourceRef(id, request.version())), request.draft() == null ? List.of() : List.of(request.draft()),
			List.of())));
	}
}
