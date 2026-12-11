package dev.junyoung.omnia.mcp.internal.curation;

import dev.junyoung.omnia.curation.AppliedChange;
import dev.junyoung.omnia.curation.AppliedDocument;
import dev.junyoung.omnia.curation.AppliedLink;
import dev.junyoung.omnia.curation.CreateChange;
import dev.junyoung.omnia.curation.CurationChange;
import dev.junyoung.omnia.curation.DocumentTarget;
import dev.junyoung.omnia.curation.LinkChange;
import dev.junyoung.omnia.curation.UpdateChange;
import dev.junyoung.omnia.knowledge.write.WriteOperation;

final class ChangeMapping {

	private ChangeMapping() {
	}

	static CurationChange toChange(ChangeInput input) {
		if (input == null || input.type() == null) {
			throw new IllegalArgumentException("각 변경에는 type(CREATE, UPDATE, LINK)이 필요하다");
		}
		return switch (input.type()) {
			case CREATE -> new CreateChange(input.ref(), input.title(), input.summary(), input.body(),
				input.tagIds(), input.newTagNames(), input.metadata());
			case UPDATE -> new UpdateChange(input.id(), input.title(), input.summary(), input.body(),
				input.tagIds(), input.newTagNames(), input.metadata());
			case LINK -> new LinkChange(new DocumentTarget(input.fromId(), input.fromRef()),
				new DocumentTarget(input.toId(), input.toRef()), input.relation());
		};
	}

	static AppliedChangeResult toResult(AppliedChange applied) {
		return switch (applied) {
			case AppliedDocument d -> new AppliedChangeResult(
				d.operation() == WriteOperation.CREATE
					? ChangeType.CREATE : ChangeType.UPDATE,
				d.ref(), d.id(), null, null, null, d.operation());
			case AppliedLink l -> new AppliedChangeResult(
				ChangeType.LINK, null, null, l.fromId(), l.toId(), l.relation(), l.operation());
		};
	}
}
