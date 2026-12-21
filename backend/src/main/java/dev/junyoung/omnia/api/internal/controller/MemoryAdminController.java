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
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.memory.ProposalService;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/memory")
@RequiredArgsConstructor
class MemoryAdminController {

	private final MemoryService memory;
	private final ProposalService proposals;

	record ProposeRequest(MemoryDraft draft, List<UUID> experienceIds) {
	}

	record ChangeRequest(int version, String action, MemoryDraft draft) {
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
		return ProposalResponse.from(proposals.propose(request.draft(), request.experienceIds(), true));
	}

	@PostMapping("/{id}")
	MemoryView change(@PathVariable UUID id, @RequestBody ChangeRequest request) {
		return memory.change(id, request.version(), request.action(), request.draft());
	}
}
