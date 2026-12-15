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
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.api.internal.controller.dto.LlmCreatedResponse;
import dev.junyoung.omnia.api.internal.controller.dto.ModelResponse;
import dev.junyoung.omnia.api.internal.controller.dto.ProviderResponse;
import dev.junyoung.omnia.api.internal.controller.dto.RegisterModelRequest;
import dev.junyoung.omnia.api.internal.controller.dto.RegisterProviderRequest;
import dev.junyoung.omnia.api.internal.controller.dto.ReplaceApiKeyRequest;
import dev.junyoung.omnia.api.internal.controller.dto.UpdateModelRequest;
import dev.junyoung.omnia.api.internal.controller.dto.UpdateProviderRequest;
import dev.junyoung.omnia.llm.administration.LlmAdministration;
import dev.junyoung.omnia.llm.administration.command.RegisterModelCommand;
import dev.junyoung.omnia.llm.administration.command.RegisterProviderCommand;
import dev.junyoung.omnia.llm.administration.command.UpdateModelCommand;
import dev.junyoung.omnia.llm.administration.command.UpdateProviderCommand;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/llm")
@RequiredArgsConstructor
class LlmAdminController {

	private final LlmAdministration administration;

	@PostMapping("/providers")
	ResponseEntity<LlmCreatedResponse> registerProvider(@RequestBody RegisterProviderRequest request) {
		UUID id = administration.registerProvider(new RegisterProviderCommand(
			request.name(), request.apiType(), request.baseUrl(), request.apiKey()));
		return ResponseEntity.status(HttpStatus.CREATED).body(new LlmCreatedResponse(id));
	}

	@GetMapping("/providers")
	List<ProviderResponse> listProviders() {
		return administration.listProviders().stream().map(ProviderResponse::from).toList();
	}

	@PutMapping("/providers/{providerId}")
	ResponseEntity<Void> updateProvider(@PathVariable UUID providerId, @RequestBody UpdateProviderRequest request) {
		administration.updateProvider(new UpdateProviderCommand(
			providerId, request.name(), request.baseUrl(), required(request.enabled())));
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/providers/{providerId}/api-key")
	ResponseEntity<Void> replaceApiKey(@PathVariable UUID providerId, @RequestBody ReplaceApiKeyRequest request) {
		administration.replaceApiKey(providerId, request.apiKey());
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/providers/{providerId}")
	ResponseEntity<Void> deleteProvider(@PathVariable UUID providerId) {
		administration.deleteProvider(providerId);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/providers/{providerId}/models")
	ResponseEntity<LlmCreatedResponse> registerModel(
		@PathVariable UUID providerId, @RequestBody RegisterModelRequest request) {
		UUID id = administration.registerModel(new RegisterModelCommand(providerId, request.modelIdentifier()));
		return ResponseEntity.status(HttpStatus.CREATED).body(new LlmCreatedResponse(id));
	}

	@GetMapping("/providers/{providerId}/models")
	List<ModelResponse> listModels(@PathVariable UUID providerId) {
		return administration.listModels(providerId).stream().map(ModelResponse::from).toList();
	}

	@PutMapping("/models/{modelId}")
	ResponseEntity<Void> updateModel(@PathVariable UUID modelId, @RequestBody UpdateModelRequest request) {
		administration.updateModel(new UpdateModelCommand(modelId, request.modelIdentifier(), required(request.enabled())));
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/models/{modelId}")
	ResponseEntity<Void> deleteModel(@PathVariable UUID modelId) {
		administration.deleteModel(modelId);
		return ResponseEntity.noContent().build();
	}

	private static boolean required(Boolean enabled) {
		if (enabled == null) {
			throw new IllegalArgumentException("enabled must not be null");
		}
		return enabled;
	}
}
