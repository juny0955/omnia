package dev.junyoung.omnia.runtime.internal.agent;

import dev.junyoung.omnia.agent.Permission;

/** 프로필의 kind로 선택되어 실행되는 내부 에이전트 구현. */
public interface InternalAgent {

	String kind();

	/** 이 종류가 실행되려면 에이전트가 가져야 하는 권한. */
	Permission requiredPermission();

	/**
	 * 정상 반환하면 실행 성공, 처리할 대상이 없어 false를 반환하면 건너뜀,
	 * 예외를 던지면 실행 실패로 기록된다.
	 * 항목별 결과는 {@link AgentExecution#recordItem}으로 남긴다.
	 */
	boolean execute(AgentExecution execution) throws Exception;
}
