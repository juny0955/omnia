package dev.junyoung.omnia.mcp.internal.curation;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

import dev.junyoung.omnia.knowledge.LinkRelation;
import dev.junyoung.omnia.knowledge.write.WriteOperation;

/** 적용된 변경 하나. 문서는 id(와 ref), 연결은 fromId·toId·relation을 채운다. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AppliedChangeResult(
	ChangeType type,
	@Nullable String ref,
	@Nullable UUID id,
	@Nullable UUID fromId,
	@Nullable UUID toId,
	@Nullable LinkRelation relation,
	WriteOperation operation
) {
}
