package dev.junyoung.omnia.runtime.administration;

import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.agent.administration.AgentNotFoundException;
import dev.junyoung.omnia.runtime.administration.command.AddScheduleCommand;
import dev.junyoung.omnia.runtime.administration.command.RegisterProfileCommand;
import dev.junyoung.omnia.runtime.administration.command.UpdateProfileCommand;
import dev.junyoung.omnia.runtime.administration.command.UpdateScheduleCommand;
import dev.junyoung.omnia.runtime.administration.exception.DuplicateProfileException;
import dev.junyoung.omnia.runtime.administration.exception.ProfileNotFoundException;
import dev.junyoung.omnia.runtime.administration.exception.TriggerNotFoundException;
import dev.junyoung.omnia.runtime.administration.summary.ProfileSummary;
import dev.junyoung.omnia.runtime.administration.summary.TriggerSummary;

/** 내부 에이전트 실행 프로필과 트리거를 관리한다. 모델과 프롬프트가 실제로 있는지는 실행할 때 확인한다. */
public interface RuntimeAdministration {

	/**
	 * @throws AgentNotFoundException 에이전트가 없을 때
	 * @throws IllegalArgumentException 내부 에이전트가 아닐 때
	 * @throws DuplicateProfileException 같은 에이전트에 같은 이름이 이미 있을 때
	 */
	UUID registerProfile(RegisterProfileCommand command);

	/** 프로필을 에이전트·이름 순으로 돌려준다. agentId가 null이면 전체. */
	List<ProfileSummary> listProfiles(UUID agentId);

	/**
	 * @throws ProfileNotFoundException 프로필이 없을 때
	 * @throws DuplicateProfileException 같은 에이전트에 같은 이름이 이미 있을 때
	 */
	void updateProfile(UpdateProfileCommand command);

	/**
	 * 프로필과 딸린 트리거를 삭제한다. 실행 이력은 남는다.
	 *
	 * @throws ProfileNotFoundException 프로필이 없을 때
	 */
	void deleteProfile(UUID profileId);

	/**
	 * @throws ProfileNotFoundException 프로필이 없을 때
	 */
	UUID addSchedule(AddScheduleCommand command);

	/**
	 * @throws ProfileNotFoundException 프로필이 없을 때
	 */
	List<TriggerSummary> listTriggers(UUID profileId);

	/**
	 * @throws TriggerNotFoundException 트리거가 없을 때
	 */
	void updateSchedule(UpdateScheduleCommand command);

	/**
	 * @throws TriggerNotFoundException 트리거가 없을 때
	 */
	void deleteTrigger(UUID triggerId);
}
