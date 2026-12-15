package dev.junyoung.omnia.decision;

import java.util.UUID;

/** 판단 이력을 연결할 대상. 다른 모듈의 값이라 존재 여부는 확인하지 않는다. */
public record Subject(String type, UUID id) {

	public Subject {
		if (type == null || type.isBlank()) {
			throw new IllegalArgumentException("type must not be blank");
		}
		if (id == null) {
			throw new IllegalArgumentException("id must not be null");
		}
	}
}
