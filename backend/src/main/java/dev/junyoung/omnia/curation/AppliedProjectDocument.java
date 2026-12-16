package dev.junyoung.omnia.curation;

import java.util.UUID;

import dev.junyoung.omnia.knowledge.write.WriteOperation;

public record AppliedProjectDocument(UUID id, WriteOperation operation) implements AppliedChange {
}
