package dev.junyoung.omnia.api.internal.security;

import java.io.IOException;

import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import dev.junyoung.omnia.agent.authentication.AgentAuthentication;
import dev.junyoung.omnia.agent.machine.Machines;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/** 토큰이 유효하면 인증 정보를 채우고, 아니면 비워 둔 채 넘겨 이후 인가 단계가 401로 거부하게 한다. */
@RequiredArgsConstructor
class BearerTokenFilter extends OncePerRequestFilter {

	private static final String PREFIX = "Bearer ";

	private final AgentAuthentication agentAuthentication;
	private final AdminTokenStore adminTokens;
	private final Machines machines;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
		throws ServletException, IOException {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header != null && header.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
			authenticate(header.substring(PREFIX.length()).trim());
		}
		chain.doFilter(request, response);
	}

	// 접두사로 관리자와 에이전트를 가른다. 관리자 토큰은 에이전트 검증으로 넘기지 않는다.
	private void authenticate(String token) {
		if (token.startsWith("omnm_")) {
			machines.authenticate(token).ifPresent(machine -> setAuthentication(new MachineAuthenticationToken(machine)));
			return;
		}
		if (token.startsWith(AdminTokenStore.PREFIX)) {
			if (adminTokens.isValid(token)) {
				setAuthentication(new AdminAuthenticationToken());
			}
			return;
		}
		agentAuthentication.authenticate(token)
			.ifPresent(agent -> setAuthentication(new AgentAuthenticationToken(agent)));
	}

	private void setAuthentication(Authentication authentication) {
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(authentication);
		SecurityContextHolder.setContext(context);
	}
}
