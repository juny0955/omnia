package dev.junyoung.omnia.knowledge.write;

import java.util.UUID;

public record DocumentWriteResult(UUID id, WriteOperation operation) {
}
