package dev.junyoung.omnia.runtime.internal.repository;

import static dev.junyoung.omnia.runtime.internal.persistence.jooq.Tables.PROFILE;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.runtime.administration.command.RegisterProfileCommand;
import dev.junyoung.omnia.runtime.administration.command.UpdateProfileCommand;
import dev.junyoung.omnia.runtime.administration.summary.ProfileSummary;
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

	public UUID insert(RegisterProfileCommand command) {
		return dsl.insertInto(PROFILE)
			.set(PROFILE.AGENT_ID, command.agentId())
			.set(PROFILE.NAME, command.name())
			.set(PROFILE.KIND, command.kind())
			.set(PROFILE.LLM_MODEL_ID, command.llmModelId())
			.set(PROFILE.PROMPT_ASSET_ID, command.promptAssetId())
			.set(PROFILE.MAX_ITEMS_PER_RUN, command.maxItemsPerRun())
			.set(PROFILE.ITEM_TIMEOUT_SECONDS, command.itemTimeoutSeconds())
			.set(PROFILE.ENABLED, command.enabled())
			.returning(PROFILE.ID)
			.fetchSingle()
			.getId();
	}

	public boolean exists(UUID id) {
		return dsl.fetchExists(PROFILE, PROFILE.ID.eq(id));
	}

	/** agentId가 null이면 전체. */
	public List<ProfileSummary> list(UUID agentId) {
		Condition condition = agentId == null ? DSL.trueCondition() : PROFILE.AGENT_ID.eq(agentId);
		return dsl.selectFrom(PROFILE)
			.where(condition)
			.orderBy(PROFILE.AGENT_ID, PROFILE.NAME)
			.fetch(r -> new ProfileSummary(r.getId(), r.getAgentId(), r.getName(), r.getKind(), r.getLlmModelId(),
				r.getPromptAssetId(), r.getMaxItemsPerRun(), r.getItemTimeoutSeconds(), r.getEnabled(),
				r.getCreatedAt(), r.getUpdatedAt()));
	}

	/** 바뀐 행이 없으면 false. */
	public boolean update(UpdateProfileCommand command) {
		return dsl.update(PROFILE)
			.set(PROFILE.NAME, command.name())
			.set(PROFILE.KIND, command.kind())
			.set(PROFILE.LLM_MODEL_ID, command.llmModelId())
			.set(PROFILE.PROMPT_ASSET_ID, command.promptAssetId())
			.set(PROFILE.MAX_ITEMS_PER_RUN, command.maxItemsPerRun())
			.set(PROFILE.ITEM_TIMEOUT_SECONDS, command.itemTimeoutSeconds())
			.set(PROFILE.ENABLED, command.enabled())
			.set(PROFILE.UPDATED_AT, DSL.currentOffsetDateTime())
			.where(PROFILE.ID.eq(command.profileId()))
			.execute() > 0;
	}

	public boolean delete(UUID id) {
		return dsl.deleteFrom(PROFILE).where(PROFILE.ID.eq(id)).execute() > 0;
	}
}
