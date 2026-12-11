package dev.junyoung.omnia.knowledge;

import java.util.UUID;

public record LinkWriteResult(UUID fromId, UUID toId, LinkRelation relation, WriteOperation operation) {
}
