package dev.junyoung.omnia.project.core;

import java.util.UUID;

public record ProjectWriteResult(UUID id, boolean changed) {
}
