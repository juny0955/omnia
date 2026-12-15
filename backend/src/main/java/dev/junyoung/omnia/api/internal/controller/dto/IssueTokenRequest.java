package dev.junyoung.omnia.api.internal.controller.dto;

/** expiresInSeconds가 null이면 만료 없는 토큰을 발급한다. */
public record IssueTokenRequest(Long expiresInSeconds) {
}
