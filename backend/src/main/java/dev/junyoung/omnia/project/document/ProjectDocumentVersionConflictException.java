package dev.junyoung.omnia.project.document;

import java.util.UUID;

public class ProjectDocumentVersionConflictException extends RuntimeException {

	public ProjectDocumentVersionConflictException(UUID id, int expectedVersion) {
		super("project document " + id + " was changed since version " + expectedVersion);
	}
}
