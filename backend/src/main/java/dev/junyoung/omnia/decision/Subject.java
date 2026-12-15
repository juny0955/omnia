package dev.junyoung.omnia.decision;

import java.util.UUID;

/** 판단 대상. 원문 대신 이 값으로 이력에서 원본을 찾는다. */
public record Subject(String type, UUID id) {

	public Subject {
		if (type == null || type.isBlank() || id == null) {
			throw new IllegalArgumentException("type and id must not be empty");
		}
	}
}
