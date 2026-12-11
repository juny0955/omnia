package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

/** agentName은 에이전트 목록에 없는 id이면 null이다. */
public record PromptAccessResponse(UUID agentId, String agentName, OffsetDateTime grantedAt) {
}
