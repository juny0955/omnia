package dev.junyoung.omnia.project.task;

import java.util.UUID;

public record TaskWriteResult(UUID id, int version, boolean changed) {
}
