package dev.junyoung.omnia.agent.machine;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import dev.junyoung.omnia.agent.administration.IssuedToken;
import dev.junyoung.omnia.agent.administration.TokenSummary;

public interface Machines {
	record Machine(UUID id, String name, String description, String status, OffsetDateTime createdAt) {}
	UUID create(String name, String description);
	void update(UUID id, String name, String description, String status);
	List<Machine> list();
	Optional<Machine> find(UUID id);
	IssuedToken issueToken(UUID id, Duration ttl);
	List<TokenSummary> listTokens(UUID id);
	void revokeToken(UUID id);
	Optional<Machine> authenticate(String token);
}
