package dev.junyoung.omnia.project;

import java.util.UUID;

public class ProjectDocumentNotFoundException extends RuntimeException {

	public ProjectDocumentNotFoundException(UUID id) {
		super("unknown project document: " + id);
	}
}
