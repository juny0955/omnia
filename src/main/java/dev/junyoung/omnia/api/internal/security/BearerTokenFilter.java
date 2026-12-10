package dev.junyoung.omnia.api.internal.security;

import java.io.IOException;

import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import dev.junyoung.omnia.agent.AgentAuthentication;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** 토큰이 유효하면 인증 정보를 채우고, 아니면 비워 둔 채 넘겨 이후 인가 단계가 401로 거부하게 한다. */
class BearerTokenFilter extends OncePerRequestFilter {

	private static final String PREFIX = "Bearer ";

	private final AgentAuthentication authentication;

	BearerTokenFilter(AgentAuthentication authentication) {
		this.authentication = authentication;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
		throws ServletException, IOException {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header != null && header.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
			authentication.authenticate(header.substring(PREFIX.length()).trim()).ifPresent(agent -> {
				SecurityContext context = SecurityContextHolder.createEmptyContext();
				context.setAuthentication(new AgentAuthenticationToken(agent));
				SecurityContextHolder.setContext(context);
			});
		}
		chain.doFilter(request, response);
	}
}
