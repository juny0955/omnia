package dev.junyoung.omnia.curation.internal.repository;

import static dev.junyoung.omnia.curation.internal.persistence.jooq.Tables.INSTRUCTION;

import java.time.OffsetDateTime;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.curation.administration.InstructionDomain;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class InstructionRepository {

	/** body가 null이면 기본 지침으로 복원한 버전이다. */
	public record Version(int version, String body, OffsetDateTime createdAt) {
	}

	private final DSLContext dsl;

	public Optional<Version> latest(InstructionDomain domain) {
		return dsl.selectFrom(INSTRUCTION)
			.where(INSTRUCTION.DOMAIN.eq(domain.name()))
			.orderBy(INSTRUCTION.VERSION.desc())
			.limit(1)
			.fetchOptional(r -> new Version(r.getVersion(), r.getBody(), r.getCreatedAt()));
	}

	/** 다음 버전 번호로 쌓는다. body가 null이면 기본 지침으로 복원한다는 뜻이다. */
	public Version insert(InstructionDomain domain, String body) {
		Field<Integer> next = DSL.field(DSL.select(DSL.coalesce(DSL.max(INSTRUCTION.VERSION), 0).plus(1))
			.from(INSTRUCTION).where(INSTRUCTION.DOMAIN.eq(domain.name())));
		return dsl.insertInto(INSTRUCTION)
			.columns(INSTRUCTION.DOMAIN, INSTRUCTION.VERSION, INSTRUCTION.BODY)
			.select(DSL.select(DSL.val(domain.name()), next, DSL.val(body, INSTRUCTION.BODY.getDataType())))
			.returning()
			.fetchSingle(r -> new Version(r.getVersion(), r.getBody(), r.getCreatedAt()));
	}
}
