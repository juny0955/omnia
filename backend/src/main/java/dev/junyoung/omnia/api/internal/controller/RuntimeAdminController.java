package dev.junyoung.omnia.api.internal.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.api.internal.controller.dto.AddScheduleRequest;
import dev.junyoung.omnia.api.internal.controller.dto.ProfileResponse;
import dev.junyoung.omnia.api.internal.controller.dto.RegisterProfileRequest;
import dev.junyoung.omnia.api.internal.controller.dto.RunDetailResponse;
import dev.junyoung.omnia.api.internal.controller.dto.RunResponse;
import dev.junyoung.omnia.api.internal.controller.dto.RuntimeCreatedResponse;
import dev.junyoung.omnia.api.internal.controller.dto.TriggerResponse;
import dev.junyoung.omnia.api.internal.controller.dto.UpdateProfileRequest;
import dev.junyoung.omnia.api.internal.controller.dto.UpdateScheduleRequest;
import dev.junyoung.omnia.runtime.administration.RuntimeAdministration;
import dev.junyoung.omnia.runtime.administration.command.AddScheduleCommand;
import dev.junyoung.omnia.runtime.administration.command.RegisterProfileCommand;
import dev.junyoung.omnia.runtime.administration.command.UpdateProfileCommand;
import dev.junyoung.omnia.runtime.administration.command.UpdateScheduleCommand;
import dev.junyoung.omnia.runtime.history.RunHistory;
import dev.junyoung.omnia.runtime.history.RunQuery;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/runtime")
@RequiredArgsConstructor
class RuntimeAdminController {

	private static final String DEFAULT_ZONE = "Asia/Seoul";

	private final RuntimeAdministration administration;
	private final RunHistory history;

	@PostMapping("/profiles")
	ResponseEntity<RuntimeCreatedResponse> registerProfile(@RequestBody RegisterProfileRequest request) {
		UUID id = administration.registerProfile(new RegisterProfileCommand(request.agentId(), request.name(),
			request.kind(), request.llmModelId(), request.promptAssetId(), required(request.maxItemsPerRun(),
			"maxItemsPerRun"), required(request.itemTimeoutSeconds(), "itemTimeoutSeconds"),
			request.enabled() == null || request.enabled()));
		return ResponseEntity.status(HttpStatus.CREATED).body(new RuntimeCreatedResponse(id));
	}

	@GetMapping("/profiles")
	List<ProfileResponse> listProfiles(@RequestParam(required = false) UUID agentId) {
		return administration.listProfiles(agentId).stream().map(ProfileResponse::from).toList();
	}

	@PutMapping("/profiles/{profileId}")
	ResponseEntity<Void> updateProfile(@PathVariable UUID profileId, @RequestBody UpdateProfileRequest request) {
		administration.updateProfile(new UpdateProfileCommand(profileId, request.name(), request.kind(),
			request.llmModelId(), request.promptAssetId(), required(request.maxItemsPerRun(), "maxItemsPerRun"),
			required(request.itemTimeoutSeconds(), "itemTimeoutSeconds"), required(request.enabled(), "enabled")));
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/profiles/{profileId}")
	ResponseEntity<Void> deleteProfile(@PathVariable UUID profileId) {
		administration.deleteProfile(profileId);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/profiles/{profileId}/triggers")
	ResponseEntity<RuntimeCreatedResponse> addSchedule(@PathVariable UUID profileId,
		@RequestBody AddScheduleRequest request) {
		UUID id = administration.addSchedule(new AddScheduleCommand(profileId, request.cron(),
			request.zone() == null ? DEFAULT_ZONE : request.zone(), request.enabled() == null || request.enabled()));
		return ResponseEntity.status(HttpStatus.CREATED).body(new RuntimeCreatedResponse(id));
	}

	@GetMapping("/profiles/{profileId}/triggers")
	List<TriggerResponse> listTriggers(@PathVariable UUID profileId) {
		return administration.listTriggers(profileId).stream().map(TriggerResponse::from).toList();
	}

	@PutMapping("/triggers/{triggerId}")
	ResponseEntity<Void> updateSchedule(@PathVariable UUID triggerId, @RequestBody UpdateScheduleRequest request) {
		administration.updateSchedule(new UpdateScheduleCommand(triggerId, request.cron(), request.zone(),
			required(request.enabled(), "enabled")));
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/triggers/{triggerId}")
	ResponseEntity<Void> deleteTrigger(@PathVariable UUID triggerId) {
		administration.deleteTrigger(triggerId);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/runs")
	List<RunResponse> listRuns(@RequestParam(required = false) UUID agentId,
		@RequestParam(required = false) UUID profileId, @RequestParam(required = false) String status,
		@RequestParam(required = false) Integer limit, @RequestParam(required = false) Integer offset) {
		return history.list(new RunQuery(agentId, profileId, status, limit, offset)).stream()
			.map(RunResponse::from).toList();
	}

	@GetMapping("/runs/{runId}")
	RunDetailResponse getRun(@PathVariable UUID runId) {
		return RunDetailResponse.from(history.get(runId));
	}

	private static <T> T required(T value, String field) {
		if (value == null)
			throw new IllegalArgumentException(field + " must not be null");
		return value;
	}
}
