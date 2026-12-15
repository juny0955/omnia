package dev.junyoung.omnia.ingestion.processing;

import java.util.UUID;

public class InboxNotFoundException extends RuntimeException {

	public InboxNotFoundException(UUID id) {
		super("unknown inbox item: " + id);
	}
}
