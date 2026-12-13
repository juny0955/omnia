package dev.junyoung.omnia.runtime.internal.repository;

import static dev.junyoung.omnia.runtime.internal.persistence.jooq.Tables.PROFILE;

import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.runtime.internal.model.ProfileConfig;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ProfileRepository {

	private final DSLContext dsl;

	public Optional<ProfileConfig> find(UUID id) {
		return dsl.selectFrom(PROFILE)
			.where(PROFILE.ID.eq(id))
			.fetchOptional(r -> new ProfileConfig(r.getId(), r.getAgentId(), r.getName(), r.getKind(),
				r.getLlmModelId(), r.getPromptAssetId(), r.getMaxItemsPerRun(), r.getItemTimeoutSeconds(),
				r.getEnabled()));
	}
}
