package dev.junyoung.omnia.curation.administration;

import java.time.OffsetDateTime;

/** 현재 쓰는 지침. 기본 지침이면 version은 null이고 body는 코드의 기본 지침이며, 복원했다면 createdAt은 복원한 시각이다. */
public record InstructionView(InstructionDomain domain, Integer version, String body, boolean usesDefault,
	OffsetDateTime createdAt) {
}
