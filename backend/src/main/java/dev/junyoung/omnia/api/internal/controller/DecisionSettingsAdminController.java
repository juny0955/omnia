package dev.junyoung.omnia.api.internal.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.decision.settings.DecisionSettingsAdministration;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/settings/decision")
@RequiredArgsConstructor
class DecisionSettingsAdminController {
	private final DecisionSettingsAdministration administration;

	@GetMapping
	DecisionSettingsAdministration.Settings get() { return administration.get(); }

	@PatchMapping
	ResponseEntity<Void> update(@RequestBody Map<String, Object> changes) {
		administration.update(changes);
		return ResponseEntity.noContent().build();
	}
}
