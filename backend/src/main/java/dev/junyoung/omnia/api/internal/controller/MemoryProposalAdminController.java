package dev.junyoung.omnia.api.internal.controller;

import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.api.internal.controller.dto.ProposalDetailResponse;
import dev.junyoung.omnia.api.internal.controller.dto.ProposalResponse;
import dev.junyoung.omnia.memory.MaintenanceRequest;
import dev.junyoung.omnia.memory.MaintenanceService;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.ProposalNotFoundException;
import dev.junyoung.omnia.memory.ProposalService;
import dev.junyoung.omnia.memory.SourceRef;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/memory/proposals")
@RequiredArgsConstructor
class MemoryProposalAdminController {

	private final ProposalService proposals;
	private final MaintenanceService maintenance;

	record DecideRequest(int version, String action) {
	}

	record ReviseRequest(int version, MemoryDraft draft) {
	}

	record CreateRequest(String action, String reason, List<SourceRef> sources, List<MemoryDraft> outputs,
		List<UUID> experienceIds) {
	}

	@GetMapping
	List<ProposalResponse> list() {
		return proposals.pending().stream().map(ProposalResponse::from).toList();
	}

	@GetMapping("/{id}")
	ProposalDetailResponse get(@PathVariable UUID id) {
		return ProposalDetailResponse.from(proposals.detail(id));
	}

	@PostMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void decide(@PathVariable UUID id, @RequestBody DecideRequest request) {
		proposals.decide(id, request.version(), request.action());
	}

	@PostMapping("/{id}/revision")
	ProposalResponse revise(@PathVariable UUID id, @RequestBody ReviseRequest request) {
		return ProposalResponse.from(proposals.revise(id, request.version(), request.draft()));
	}

	@PostMapping
	ProposalResponse create(@RequestBody CreateRequest request) {
		return ProposalResponse.from(maintenance.create(new MaintenanceRequest(request.action(), "ADMIN",
			request.reason(), request.sources(), request.outputs(), request.experienceIds())));
	}

	@ExceptionHandler(ConcurrentModificationException.class)
	ProblemDetail conflict(ConcurrentModificationException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
	}

	@ExceptionHandler(ProposalNotFoundException.class)
	ProblemDetail notFound(ProposalNotFoundException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
	}
}
