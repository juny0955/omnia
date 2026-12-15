package dev.junyoung.omnia.agent.administration;

import java.util.UUID;

public class CredentialNotFoundException extends RuntimeException {

	public CredentialNotFoundException(UUID credentialId) {
		super("unknown credential: " + credentialId);
	}
}
