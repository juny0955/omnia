package dev.junyoung.omnia.api.internal.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import dev.junyoung.omnia.agent.administration.AgentNotFoundException;
import dev.junyoung.omnia.agent.administration.CredentialNotFoundException;
import dev.junyoung.omnia.agent.administration.DuplicateAgentNameException;
import dev.junyoung.omnia.agent.administration.InternalAgentTokenException;
import dev.junyoung.omnia.registry.AssetNotFoundException;
import dev.junyoung.omnia.registry.DuplicateAssetException;

@RestControllerAdvice(basePackageClasses = AdminExceptionHandler.class)
class AdminExceptionHandler {

	@ExceptionHandler(IllegalArgumentException.class)
	ProblemDetail badRequest(IllegalArgumentException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
	}

	@ExceptionHandler({AgentNotFoundException.class, CredentialNotFoundException.class, AssetNotFoundException.class})
	ProblemDetail notFound(RuntimeException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
	}

	@ExceptionHandler({DuplicateAgentNameException.class, DuplicateAssetException.class, InternalAgentTokenException.class})
	ProblemDetail conflict(RuntimeException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
	}
}
