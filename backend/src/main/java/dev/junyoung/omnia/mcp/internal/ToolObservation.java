package dev.junyoung.omnia.mcp.internal;

import java.util.List;
import java.util.Map;

import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.aop.Advisor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.beans.factory.config.BeanDefinition;

import dev.junyoung.omnia.mcp.internal.knowledge.KnowledgeSearchResult;
import dev.junyoung.omnia.mcp.internal.knowledge.KnowledgeTagsResult;
import dev.junyoung.omnia.mcp.internal.memory.MemorySearchResult;
import dev.junyoung.omnia.mcp.internal.project.ProjectDocumentListResult;
import dev.junyoung.omnia.mcp.internal.project.ProjectListResult;
import dev.junyoung.omnia.mcp.internal.project.ProjectTaskListResult;

@Configuration(proxyBeanMethods = false)
class ToolObservation {
	static final ThreadLocal<State> CURRENT = new ThreadLocal<>();

	static class State {
		Throwable error;
		Integer count;
	}

	@Bean
	@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
	static Advisor toolObservationAdvisor() {
		var pointcut = new AnnotationMatchingPointcut(null, McpTool.class, true);
		var advisor = new DefaultPointcutAdvisor(pointcut, (MethodInterceptor) invocation -> {
			try {
				Object result = invocation.proceed();
				State state = CURRENT.get();
				try {
					if (state != null) state.count = switch (result) {
						case KnowledgeSearchResult r -> r.documents().size();
						case MemorySearchResult r -> r.memories().size();
						case KnowledgeTagsResult r -> r.tags().size();
						case ProjectListResult r -> r.projects().size();
						case ProjectDocumentListResult r -> r.documents().size();
						case ProjectTaskListResult r -> r.tasks().size();
						case Map<?, ?> r when r.get("proposals") instanceof List<?> l -> l.size();
						case null, default -> null;
					};
				} catch (Exception ignored) {
				}
				return result;
			} catch (Throwable e) {
				State state = CURRENT.get();
				if (state != null) state.error = e;
				throw e;
			}
		});
		advisor.setOrder(100);
		return advisor;
	}
}
