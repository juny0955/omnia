package dev.junyoung.omnia.llm.internal.repository;

import static dev.junyoung.omnia.llm.internal.persistence.jooq.Tables.MODEL;
import static dev.junyoung.omnia.llm.internal.persistence.jooq.Tables.PROVIDER;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.llm.ApiType;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ProviderRepository {

	private final DSLContext dsl;

	public void insert(UUID id, String name, ApiType apiType, String baseUrl, byte[] apiKey) {
		dsl.insertInto(PROVIDER)
			.set(PROVIDER.ID, id)
			.set(PROVIDER.NAME, name)
			.set(PROVIDER.API_TYPE, apiType.name())
			.set(PROVIDER.BASE_URL, baseUrl)
			.set(PROVIDER.API_KEY, apiKey)
			.execute();
	}

	public List<ProviderRow> list() {
		return dsl.select(PROVIDER.ID, PROVIDER.NAME, PROVIDER.API_TYPE, PROVIDER.BASE_URL, PROVIDER.API_KEY,
				PROVIDER.ENABLED, PROVIDER.CREATED_AT, PROVIDER.UPDATED_AT)
			.from(PROVIDER)
			.orderBy(PROVIDER.NAME)
			.fetch(r -> new ProviderRow(r.value1(), r.value2(), ApiType.valueOf(r.value3()), r.value4(), r.value5(),
				r.value6(), r.value7(), r.value8()));
	}

	public boolean exists(UUID id) {
		return dsl.fetchExists(PROVIDER, PROVIDER.ID.eq(id));
	}

	/** 바뀐 행이 없으면 false. */
	public boolean update(UUID id, String name, String baseUrl, boolean enabled) {
		return dsl.update(PROVIDER)
			.set(PROVIDER.NAME, name)
			.set(PROVIDER.BASE_URL, baseUrl)
			.set(PROVIDER.ENABLED, enabled)
			.set(PROVIDER.UPDATED_AT, DSL.currentOffsetDateTime())
			.where(PROVIDER.ID.eq(id))
			.execute() > 0;
	}

	public boolean updateApiKey(UUID id, byte[] apiKey) {
		return dsl.update(PROVIDER)
			.set(PROVIDER.API_KEY, apiKey)
			.set(PROVIDER.UPDATED_AT, DSL.currentOffsetDateTime())
			.where(PROVIDER.ID.eq(id))
			.execute() > 0;
	}

	public boolean hasModels(UUID id) {
		return dsl.fetchExists(MODEL, MODEL.PROVIDER_ID.eq(id));
	}

	public boolean delete(UUID id) {
		return dsl.deleteFrom(PROVIDER).where(PROVIDER.ID.eq(id)).execute() > 0;
	}

	public record ProviderRow(UUID id, String name, ApiType apiType, String baseUrl, byte[] apiKey, boolean enabled,
		OffsetDateTime createdAt, OffsetDateTime updatedAt) {
	}
}
