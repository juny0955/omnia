package dev.junyoung.omnia.runtime.internal.agent;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.stereotype.Component;

/** 등록된 내부 에이전트 구현을 kind로 찾는다. 같은 kind를 선언한 구현이 둘이면 시작할 때 실패한다. */
@Component
public class InternalAgents {

	private final Map<String, InternalAgent> byKind = new TreeMap<>();

	public InternalAgents(List<InternalAgent> agents) {
		for (InternalAgent agent : agents) {
			InternalAgent previous = byKind.put(agent.kind(), agent);
			if (previous != null)
				throw new IllegalStateException("같은 kind를 선언한 내부 에이전트가 둘 이상이다: " + agent.kind() + " ("
					+ previous.getClass().getName() + ", " + agent.getClass().getName() + ")");
		}
	}

	public Optional<InternalAgent> find(String kind) {
		return Optional.ofNullable(byKind.get(kind));
	}

	public boolean supports(String kind) {
		return byKind.containsKey(kind);
	}

	/** 지원하는 kind를 이름 순으로 돌려준다. */
	public Set<String> kinds() {
		return Collections.unmodifiableSet(byKind.keySet());
	}
}
