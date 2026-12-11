package dev.junyoung.omnia.ingestion.processing;

import java.util.UUID;

import dev.junyoung.omnia.ingestion.InboxStatus;

/** PROCESSING 상태가 아닌 항목을 처리하려 할 때 던진다. */
public class InboxNotProcessingException extends RuntimeException {

	public InboxNotProcessingException(UUID id, InboxStatus status) {
		super("inbox item " + id + " is not being processed (status: " + status + ")");
	}
}
