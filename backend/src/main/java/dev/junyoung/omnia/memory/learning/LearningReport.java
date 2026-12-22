package dev.junyoung.omnia.memory.learning;

/**
 * @param examined 이번에 처음 본 경험 수
 * @param duplicates 이미 근거로 센 경험과 같아 버린 수
 * @param proposed 새로 만든 후보 수
 * @param attached 기존 후보에 덧붙인 근거 수
 * @param findings 검토 대기 신호 수
 * @param suppressed 거절·보관된 규칙과 겹쳐 억제한 경험 수
 * @param deferred 기준에 못 미쳐 더 쌓이길 기다리는 경험 수
 */
public record LearningReport(int examined, int duplicates, int proposed, int attached, int findings, int suppressed,
	int deferred, int failed, String error) {

	public static final LearningReport EMPTY = new LearningReport(0, 0, 0, 0, 0, 0, 0, 0, null);

	public LearningReport(int examined, int duplicates, int proposed, int attached, int findings, int suppressed, int deferred) {
		this(examined, duplicates, proposed, attached, findings, suppressed, deferred, 0, null);
	}

	/** 모델을 부를 새 경험이 있었는지. */
	public boolean analyzed() {
		return examined > duplicates;
	}
}
