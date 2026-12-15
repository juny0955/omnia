package dev.junyoung.omnia.ingestion.query;

import java.time.OffsetDateTime;

import dev.junyoung.omnia.ingestion.processing.ProcessingOperation;

public record TargetHistory(ProcessingOperation operation, OffsetDateTime processedAt) {
}
