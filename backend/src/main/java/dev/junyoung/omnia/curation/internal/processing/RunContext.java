package dev.junyoung.omnia.curation.internal.processing;

import java.time.Duration;
import java.util.UUID;

import dev.junyoung.omnia.curation.internal.executor.CurationExecutor;

/** 항목 처리에 필요한, 실행 시작 시점에 고정된 값. */
public record RunContext(UUID agentId, CurationExecutor.Session session, String systemPrompt, Duration itemTimeout) {
}
