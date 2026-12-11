package dev.junyoung.omnia.knowledge;

public class TagNotFoundException extends RuntimeException {

	public TagNotFoundException(int tagId) {
		super("unknown tag: " + tagId);
	}
}
