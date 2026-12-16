package dev.junyoung.omnia.curation.internal.model;

import java.util.UUID;

public record RunResult(UUID runId, RunStatus status) {
}
