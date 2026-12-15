package dev.junyoung.omnia.knowledge.write;

import java.util.UUID;

import dev.junyoung.omnia.knowledge.LinkRelation;

public record LinkWriteResult(UUID fromId, UUID toId, LinkRelation relation, WriteOperation operation) {
}
