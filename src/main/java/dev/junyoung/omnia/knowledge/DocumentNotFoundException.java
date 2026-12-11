package dev.junyoung.omnia.knowledge;

import java.util.UUID;

public class DocumentNotFoundException extends RuntimeException {

	public DocumentNotFoundException(UUID id) {
		super("unknown document: " + id);
	}
}
