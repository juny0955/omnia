package dev.junyoung.omnia.runtime.internal;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import dev.junyoung.omnia.runtime.internal.curator.DecisionValidator;
import dev.junyoung.omnia.runtime.internal.curator.ToolLimits;

/** runtime 모듈의 스케줄링 활성화와 큐레이터·스케줄러가 쓰는 설정 빈. */
@Configuration
@EnableScheduling
class RuntimeConfig {

	/** 읽기 도구의 호출·결과 크기 상한. */
	@Bean
	ToolLimits toolLimits() {
		return ToolLimits.defaults();
	}

	/** 큐레이션 결정 검증기. */
	@Bean
	DecisionValidator decisionValidator() {
		return DecisionValidator.withDefaults();
	}

	/** 스케줄이 도래한 실행을 각자 가상 스레드에서 돌린다. */
	@Bean(destroyMethod = "shutdown")
	ExecutorService schedulerExecutor() {
		return Executors.newVirtualThreadPerTaskExecutor();
	}

	/** 항목 하나의 LLM 호출을 별도 가상 스레드에서 돌려 제한 시간을 강제한다. 종료할 때 진행 중인 호출을 끊는다. */
	@Bean(destroyMethod = "shutdownNow")
	ExecutorService itemExecutor() {
		return Executors.newVirtualThreadPerTaskExecutor();
	}
}
