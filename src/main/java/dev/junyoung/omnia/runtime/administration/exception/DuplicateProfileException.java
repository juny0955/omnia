package dev.junyoung.omnia.runtime.administration.exception;

public class DuplicateProfileException extends RuntimeException {

	public DuplicateProfileException(String name) {
		super("같은 에이전트에 이미 있는 프로필 이름입니다: " + name);
	}
}
