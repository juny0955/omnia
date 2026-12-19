package dev.junyoung.omnia.memory.maintenance;

/** 유지보수 분석이 쓰는 모델 호출. 호출자(큐레이션)가 제한 시간과 함께 제공한다. */
public interface MaintenanceLlm {

	MaintenanceDecision decide(String system, String user) throws Exception;
}
