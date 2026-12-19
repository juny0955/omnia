package dev.junyoung.omnia.memory;

import java.util.UUID;

public class ProposalNotFoundException extends RuntimeException {
	public ProposalNotFoundException(UUID id) {
		super("제안을 찾을 수 없다: " + id);
	}
}
