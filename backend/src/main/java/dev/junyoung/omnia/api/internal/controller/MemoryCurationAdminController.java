package dev.junyoung.omnia.api.internal.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.api.internal.controller.dto.CurationRunStartedResponse;
import dev.junyoung.omnia.curation.administration.MemoryCurationAdministration;
import dev.junyoung.omnia.curation.administration.UpdateMemoryCurationSetting;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/curation/memory")
@RequiredArgsConstructor
class MemoryCurationAdminController {
	private final MemoryCurationAdministration administration;

	record SettingRequest(Boolean enabled, UUID llmModelId, String cron, String zone, Integer timeoutSeconds) {}

	@GetMapping("/settings")
	MemoryCurationAdministration.Setting setting() { return administration.getSetting(); }

	@PutMapping("/settings")
	ResponseEntity<Void> update(@RequestBody SettingRequest request) {
		if (request.enabled() == null || request.timeoutSeconds() == null)
			throw new IllegalArgumentException("enabled and timeoutSeconds are required");
		administration.updateSetting(new UpdateMemoryCurationSetting(request.enabled(), request.llmModelId(),
			request.cron(), request.zone(), request.timeoutSeconds()));
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/runs")
	ResponseEntity<CurationRunStartedResponse> run() {
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(new CurationRunStartedResponse(administration.runNow()));
	}

	@GetMapping("/runs")
	List<MemoryCurationAdministration.Run> runs(@RequestParam(required = false) String status,
		@RequestParam(required = false) Integer limit, @RequestParam(required = false) Integer offset) {
		return administration.listRuns(status, limit, offset);
	}

	@GetMapping("/runs/{runId}")
	MemoryCurationAdministration.Run run(@PathVariable UUID runId) { return administration.getRun(runId); }
}
