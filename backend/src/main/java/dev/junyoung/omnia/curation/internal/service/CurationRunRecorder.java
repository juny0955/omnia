package dev.junyoung.omnia.curation.internal.service;

import java.util.UUID;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.internal.model.ItemRecord;
import dev.junyoung.omnia.curation.internal.model.RunStart;
import dev.junyoung.omnia.curation.internal.model.RunStatus;
import dev.junyoung.omnia.curation.internal.repository.CurationRunRepository;
import dev.junyoung.omnia.memory.learning.LearningReport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 실행 이력을 기록한다. 호출자의 작업과 별개로 바로 커밋되어 실행 중에도 이력이 보인다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CurationRunRecorder {

	static final String ABORT_MESSAGE = "서버 비정상 종료로 중단됨";

	private final CurationRunRepository runs;

	public UUID start(RunStart start) {
		return runs.insert(start);
	}

	public void recordItem(UUID runId, ItemRecord item) {
		runs.insertItem(runId, item);
	}

	public void recordLearning(UUID runId, LearningReport report) {
		runs.insertLearning(runId, report);
	}

	/** 이미 끝난 실행이면 false. */
	public boolean finish(UUID runId, RunStatus status, String errorMessage) {
		if (status == RunStatus.RUNNING)
			throw new IllegalArgumentException("RUNNING으로 종료할 수 없습니다");
		return runs.finish(runId, status, errorMessage);
	}

	/** 실행에 쓴 모델의 식별자를 남긴다. 이미 끝난 실행이면 false. */
	public boolean recordModel(UUID runId, String model) {
		return runs.updateModel(runId, model);
	}

	/** 실행이 쓴 지침 버전을 남긴다. 기본 지침이면 version은 null이다. */
	public void recordInstruction(UUID runId, InstructionDomain domain, Integer version) {
		runs.insertInstruction(runId, domain, version);
	}

	/** 서버가 한 대라는 전제로, 기동 시 남아 있는 RUNNING은 모두 중단된 실행으로 본다. */
	@EventListener(ApplicationReadyEvent.class)
	public int abortInterrupted() {
		int aborted = runs.abortRunning(ABORT_MESSAGE);
		if (aborted > 0)
			log.warn("중단된 큐레이션 실행 {}건을 ABORTED로 정리했습니다", aborted);
		return aborted;
	}
}
