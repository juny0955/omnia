package dev.junyoung.omnia.memory.maintenance;

/** 해결되지 않은 학습 발견과 부정 피드백을 모델로 검토해 유지보수 제안을 만든다. ACTIVE 기억은 바꾸지 않는다. */
public interface MaintenanceAnalysis {

	/** 새 검토 대상이 없으면 모델을 부르지 않는다. 한 번에 최대 max개 입력만 묻고 만든 제안 수를 돌려준다. */
	int analyze(MaintenanceLlm llm, int max);
}
