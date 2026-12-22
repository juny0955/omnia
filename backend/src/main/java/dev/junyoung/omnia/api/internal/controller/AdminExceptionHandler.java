package dev.junyoung.omnia.api.internal.controller;

import java.util.ConcurrentModificationException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import dev.junyoung.omnia.agent.administration.AgentNotFoundException;
import dev.junyoung.omnia.agent.machine.MachineNotFoundException;
import dev.junyoung.omnia.agent.administration.CredentialNotFoundException;
import dev.junyoung.omnia.agent.administration.DuplicateAgentNameException;
import dev.junyoung.omnia.agent.administration.InternalAgentTokenException;
import dev.junyoung.omnia.curation.history.CurationRunNotFoundException;
import dev.junyoung.omnia.curation.administration.MemoryCurationRunNotFoundException;
import dev.junyoung.omnia.curation.administration.MemoryCurationUnavailableException;
import dev.junyoung.omnia.ingestion.processing.InboxNotFoundException;
import dev.junyoung.omnia.knowledge.DocumentNotFoundException;
import dev.junyoung.omnia.crypto.MasterKeyNotConfiguredException;
import dev.junyoung.omnia.llm.administration.exception.DuplicateModelException;
import dev.junyoung.omnia.llm.administration.exception.DuplicateProviderException;
import dev.junyoung.omnia.llm.administration.exception.ModelNotFoundException;
import dev.junyoung.omnia.llm.administration.exception.ProviderInUseException;
import dev.junyoung.omnia.llm.administration.exception.ProviderNotFoundException;
import dev.junyoung.omnia.project.ProjectDocumentNotFoundException;
import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.TaskNotFoundException;
import dev.junyoung.omnia.project.task.InvalidTaskException;
import dev.junyoung.omnia.project.task.TaskVersionConflictException;
import dev.junyoung.omnia.registry.AssetNotFoundException;
import dev.junyoung.omnia.registry.DuplicateAssetException;
import dev.junyoung.omnia.runtime.administration.exception.DuplicateProfileException;
import dev.junyoung.omnia.runtime.administration.exception.ProfileNotFoundException;
import dev.junyoung.omnia.runtime.administration.exception.TriggerNotFoundException;
import dev.junyoung.omnia.runtime.history.RunNotFoundException;

@RestControllerAdvice(basePackageClasses = AdminExceptionHandler.class)
class AdminExceptionHandler {

	@ExceptionHandler({IllegalArgumentException.class, InvalidTaskException.class})
	ProblemDetail badRequest(RuntimeException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
	}

	@ExceptionHandler({AgentNotFoundException.class, MachineNotFoundException.class, CredentialNotFoundException.class, AssetNotFoundException.class,
		ProviderNotFoundException.class, ModelNotFoundException.class, ProfileNotFoundException.class,
		TriggerNotFoundException.class, RunNotFoundException.class, CurationRunNotFoundException.class, MemoryCurationRunNotFoundException.class, InboxNotFoundException.class,
		DocumentNotFoundException.class, ProjectNotFoundException.class, ProjectDocumentNotFoundException.class,
		TaskNotFoundException.class})
	ProblemDetail notFound(RuntimeException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
	}

	@ExceptionHandler({DuplicateAgentNameException.class, DuplicateAssetException.class, InternalAgentTokenException.class,
		DuplicateProviderException.class, DuplicateModelException.class, ProviderInUseException.class,
		DuplicateProfileException.class, TaskVersionConflictException.class, ConcurrentModificationException.class, MemoryCurationUnavailableException.class})
	ProblemDetail conflict(RuntimeException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
	}

	@ExceptionHandler(MasterKeyNotConfiguredException.class)
	ProblemDetail masterKeyMissing(MasterKeyNotConfiguredException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
	}
}
