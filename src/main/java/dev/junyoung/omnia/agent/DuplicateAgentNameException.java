package dev.junyoung.omnia.agent;

public class DuplicateAgentNameException extends RuntimeException {

	public DuplicateAgentNameException(String name) {
		super("agent name already exists: " + name);
	}
}
