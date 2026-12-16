package dev.junyoung.omnia.curation.internal;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import dev.junyoung.omnia.curation.internal.executor.ToolLimits;
import dev.junyoung.omnia.curation.internal.processing.DecisionValidator;
import dev.junyoung.omnia.curation.internal.processing.ProjectDecisionValidator;

/** curation 모듈의 스케줄링 활성화와 큐레이션이 쓰는 설정 빈. */
@Configuration
@EnableScheduling
@EnableConfigurationProperties({CurationProperties.class, DecisionProperties.class})
class CurationConfig {

	/** 읽기 도구의 호출·결과 크기 상한. omnia.curation.tools.* 값에서 만든다. */
	@Bean
	ToolLimits toolLimits(CurationProperties properties) {
		return properties.toolLimits();
	}

	/** 큐레이션 결정 검증기. omnia.curation.max-changes 값에서 만든다. */
	@Bean
	DecisionValidator decisionValidator(CurationProperties properties) {
		return properties.decisionValidator();
	}

	@Bean
	ProjectDecisionValidator projectDecisionValidator(CurationProperties properties) {
		return new ProjectDecisionValidator(properties.maxChanges(), properties.tools().maxBodyChars());
	}

	/** 스케줄이 도래하거나 수동으로 시작한 실행을 각자 가상 스레드에서 돌린다. 종료할 때 진행 중인 실행을 끊는다. */
	@Bean(destroyMethod = "shutdownNow")
	ExecutorService curationRunExecutor() {
		return Executors.newVirtualThreadPerTaskExecutor();
	}

	/** 항목 하나의 LLM 호출을 별도 가상 스레드에서 돌려 제한 시간을 강제한다. 종료할 때 진행 중인 호출을 끊는다. */
	@Bean(destroyMethod = "shutdownNow")
	ExecutorService curationItemExecutor() {
		return Executors.newVirtualThreadPerTaskExecutor();
	}
}
