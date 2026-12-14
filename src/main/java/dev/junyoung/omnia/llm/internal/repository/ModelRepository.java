package dev.junyoung.omnia.llm.internal.repository;

import static dev.junyoung.omnia.llm.internal.persistence.jooq.Tables.MODEL;
import static dev.junyoung.omnia.llm.internal.persistence.jooq.Tables.PROVIDER;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.llm.ApiType;
import dev.junyoung.omnia.llm.administration.summary.ModelSummary;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ModelRepository {

	private final DSLContext dsl;

	public UUID insert(UUID providerId, String modelIdentifier) {
		return dsl.insertInto(MODEL)
			.set(MODEL.PROVIDER_ID, providerId)
			.set(MODEL.MODEL_IDENTIFIER, modelIdentifier)
			.returning(MODEL.ID)
			.fetchSingle()
			.getId();
	}

	public List<ModelSummary> listByProvider(UUID providerId) {
		return dsl.select(MODEL.ID, MODEL.PROVIDER_ID, MODEL.MODEL_IDENTIFIER, MODEL.ENABLED, MODEL.CREATED_AT,
				MODEL.UPDATED_AT)
			.from(MODEL)
			.where(MODEL.PROVIDER_ID.eq(providerId))
			.orderBy(MODEL.MODEL_IDENTIFIER)
			.fetch(r -> new ModelSummary(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6()));
	}

	/** 바뀐 행이 없으면 false. */
	public boolean update(UUID id, String modelIdentifier, boolean enabled) {
		return dsl.update(MODEL)
			.set(MODEL.MODEL_IDENTIFIER, modelIdentifier)
			.set(MODEL.ENABLED, enabled)
			.set(MODEL.UPDATED_AT, DSL.currentOffsetDateTime())
			.where(MODEL.ID.eq(id))
			.execute() > 0;
	}

	public boolean delete(UUID id) {
		return dsl.deleteFrom(MODEL).where(MODEL.ID.eq(id)).execute() > 0;
	}

	public Optional<String> findModelIdentifier(UUID modelId) {
		return dsl.select(MODEL.MODEL_IDENTIFIER).from(MODEL).where(MODEL.ID.eq(modelId)).fetchOptional(r -> r.value1());
	}

	public Optional<ClientSource> findClientSource(UUID modelId) {
		return dsl.select(MODEL.ID, MODEL.PROVIDER_ID, MODEL.MODEL_IDENTIFIER, MODEL.ENABLED, PROVIDER.ENABLED,
				PROVIDER.API_TYPE, PROVIDER.BASE_URL, PROVIDER.API_KEY)
			.from(MODEL)
			.join(PROVIDER).on(PROVIDER.ID.eq(MODEL.PROVIDER_ID))
			.where(MODEL.ID.eq(modelId))
			.fetchOptional(r -> new ClientSource(r.value1(), r.value2(), r.value3(), r.value4() && r.value5(),
				ApiType.valueOf(r.value6()), r.value7(), r.value8()));
	}

	/** 모델과 provider가 모두 활성일 때만 enabled가 true다. */
	public record ClientSource(UUID modelId, UUID providerId, String modelIdentifier, boolean enabled,
		ApiType apiType, String baseUrl, byte[] apiKey) {
	}
}
