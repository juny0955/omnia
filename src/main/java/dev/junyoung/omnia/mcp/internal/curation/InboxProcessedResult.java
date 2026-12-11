package dev.junyoung.omnia.mcp.internal.curation;

import java.util.UUID;

import dev.junyoung.omnia.ingestion.InboxStatus;

/** inbox_reject·inbox_fail 도구의 출력. status는 처리 후 항목의 상태이다. */
public record InboxProcessedResult(UUID inboxId, InboxStatus status) {
}
