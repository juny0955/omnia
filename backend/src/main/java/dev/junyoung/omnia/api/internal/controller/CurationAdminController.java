package dev.junyoung.omnia.api.internal.controller;
import dev.junyoung.omnia.curation.administration.CurationTuning;
import dev.junyoung.omnia.api.internal.controller.dto.UpdateCurationTuningRequest;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.api.internal.controller.dto.CurationRunDetailResponse;
import dev.junyoung.omnia.api.internal.controller.dto.CurationRunResponse;
import dev.junyoung.omnia.api.internal.controller.dto.CurationRunStartedResponse;
import dev.junyoung.omnia.api.internal.controller.dto.CurationSettingResponse;
import dev.junyoung.omnia.api.internal.controller.dto.InstructionResponse;
import dev.junyoung.omnia.api.internal.controller.dto.UpdateCurationSettingRequest;
import dev.junyoung.omnia.api.internal.controller.dto.UpdateInstructionRequest;
import dev.junyoung.omnia.curation.administration.CurationAdministration;
import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.administration.UpdateSettingCommand;
import dev.junyoung.omnia.curation.history.CurationRunHistory;
import dev.junyoung.omnia.curation.history.CurationRunQuery;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/curation")
@RequiredArgsConstructor
class CurationAdminController {

	private static final String DEFAULT_ZONE = "Asia/Seoul";

	private final CurationAdministration administration;
	private final CurationRunHistory history;

	@GetMapping("/tuning")
	CurationTuning getTuning() {
		return administration.getTuning();
	}

	@PatchMapping("/tuning")
	ResponseEntity<Void> updateTuning(@RequestBody JsonNode body) {
		administration.updateTuning(UpdateCurationTuningRequest.parse(body));
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/settings")
	CurationSettingResponse getSetting() {
		return CurationSettingResponse.from(administration.getSetting());
	}

	@PutMapping("/settings")
	ResponseEntity<Void> updateSetting(@RequestBody UpdateCurationSettingRequest request) {
		administration.updateSetting(new UpdateSettingCommand(required(request.enabled(), "enabled"),
			request.llmModelId(), request.agentId(), request.cron(),
			request.zone() == null ? DEFAULT_ZONE : request.zone(),
			required(request.maxItemsPerRun(), "maxItemsPerRun"),
			required(request.itemTimeoutSeconds(), "itemTimeoutSeconds")));
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/instructions/{domain}")
	InstructionResponse getInstruction(@PathVariable String domain) {
		return InstructionResponse.from(administration.getInstruction(domain(domain)));
	}

	@PutMapping("/instructions/{domain}")
	InstructionResponse updateInstruction(@PathVariable String domain, @RequestBody UpdateInstructionRequest request) {
		return InstructionResponse.from(administration.updateInstruction(domain(domain), request.body()));
	}

	@PostMapping("/instructions/{domain}/restore")
	InstructionResponse restoreInstruction(@PathVariable String domain) {
		return InstructionResponse.from(administration.restoreInstruction(domain(domain)));
	}

	@PostMapping("/runs")
	ResponseEntity<CurationRunStartedResponse> runNow() {
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(new CurationRunStartedResponse(administration.runNow()));
	}

	@GetMapping("/runs")
	List<CurationRunResponse> listRuns(@RequestParam(required = false) String status,
		@RequestParam(required = false) Integer limit, @RequestParam(required = false) Integer offset) {
		return history.list(new CurationRunQuery(status, limit, offset)).stream()
			.map(CurationRunResponse::from).toList();
	}

	@GetMapping("/runs/{runId}")
	CurationRunDetailResponse getRun(@PathVariable UUID runId) {
		return CurationRunDetailResponse.from(history.get(runId));
	}

	private static InstructionDomain domain(String domain) {
		try {
			return InstructionDomain.valueOf(domain.strip().toUpperCase());
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("domain must be one of " + List.of(InstructionDomain.values()));
		}
	}

	private static <T> T required(T value, String field) {
		if (value == null)
			throw new IllegalArgumentException(field + " must not be null");
		return value;
	}
}
