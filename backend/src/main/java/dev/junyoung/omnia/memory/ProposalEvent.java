package dev.junyoung.omnia.memory;

import java.time.OffsetDateTime;

public record ProposalEvent(int version, String event, String actor, String note, OffsetDateTime createdAt) {
}
