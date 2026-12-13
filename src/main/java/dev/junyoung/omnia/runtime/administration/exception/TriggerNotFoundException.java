package dev.junyoung.omnia.runtime.administration.exception;

import java.util.UUID;

public class TriggerNotFoundException extends RuntimeException {

	public TriggerNotFoundException(UUID triggerId) {
		super("트리거를 찾을 수 없습니다: " + triggerId);
	}
}
