package dev.junyoung.omnia.project.task;

/** 상태 전이나 상위 작업 지정이 규칙에 맞지 않을 때. */
public class InvalidTaskException extends RuntimeException {

	public InvalidTaskException(String message) {
		super(message);
	}
}
