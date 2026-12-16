package dev.junyoung.omnia.curation.internal.processing;

import dev.junyoung.omnia.curation.internal.model.ItemRecord;
import dev.junyoung.omnia.decision.DecisionUnavailableException;

public class RoutingUnavailableException extends RuntimeException {

	private final ItemRecord item;

	RoutingUnavailableException(ItemRecord item, DecisionUnavailableException cause) {
		super(item.errorMessage(), cause);
		this.item = item;
	}

	public ItemRecord item() {
		return item;
	}
}
