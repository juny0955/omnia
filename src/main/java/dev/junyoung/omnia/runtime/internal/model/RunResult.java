package dev.junyoung.omnia.runtime.internal.model;

import java.util.UUID;

public record RunResult(UUID runId, RunStatus status) {
}
