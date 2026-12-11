package dev.junyoung.omnia.knowledge;

import java.util.UUID;

public record DocumentWriteResult(UUID id, WriteOperation operation) {
}
