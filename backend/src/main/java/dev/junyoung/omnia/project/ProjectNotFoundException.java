package dev.junyoung.omnia.project;

import java.util.UUID;

public class ProjectNotFoundException extends RuntimeException {

	public ProjectNotFoundException(UUID id) {
		super("unknown project: " + id);
	}
}
