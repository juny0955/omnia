package dev.junyoung.omnia.curation;

import java.util.UUID;

import dev.junyoung.omnia.knowledge.write.WriteOperation;

/** 만들거나 수정한 문서. ref는 CreateChange에 준 값이며 없으면 null이다. */
public record AppliedDocument(String ref, UUID id, WriteOperation operation) implements AppliedChange {
}
