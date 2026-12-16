package dev.junyoung.omnia.curation.internal.model;

import java.util.UUID;

/** 내장 실행의 처리자로 쓰는 시스템 에이전트. 마이그레이션이 같은 id로 만든다. */
public final class SystemAgent {

	public static final UUID ID = UUID.fromString("00000000-0000-4000-8000-000000000001");

	private SystemAgent() {
	}
}
