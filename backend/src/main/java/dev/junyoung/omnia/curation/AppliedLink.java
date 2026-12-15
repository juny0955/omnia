package dev.junyoung.omnia.curation;

import java.util.UUID;

import dev.junyoung.omnia.knowledge.LinkRelation;
import dev.junyoung.omnia.knowledge.write.WriteOperation;

public record AppliedLink(UUID fromId, UUID toId, LinkRelation relation, WriteOperation operation)
	implements AppliedChange {
}
