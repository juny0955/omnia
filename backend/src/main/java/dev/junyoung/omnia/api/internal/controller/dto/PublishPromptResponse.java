package dev.junyoung.omnia.api.internal.controller.dto;

/** created가 false이면 최신 버전과 본문이 같아 새 버전을 만들지 않은 것이다. */
public record PublishPromptResponse(int version, boolean created) {
}
