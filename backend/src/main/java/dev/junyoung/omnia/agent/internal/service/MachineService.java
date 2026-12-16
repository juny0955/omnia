package dev.junyoung.omnia.agent.internal.service;

import static dev.junyoung.omnia.agent.internal.persistence.jooq.Tables.MACHINE;
import static dev.junyoung.omnia.agent.internal.persistence.jooq.Tables.MACHINE_CREDENTIAL;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import dev.junyoung.omnia.agent.administration.CredentialNotFoundException;
import dev.junyoung.omnia.agent.administration.IssuedToken;
import dev.junyoung.omnia.agent.administration.TokenSummary;
import dev.junyoung.omnia.agent.machine.Machines;
import dev.junyoung.omnia.agent.machine.MachineNotFoundException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class MachineService implements Machines {
 private final DSLContext dsl;
 private final Clock clock;
 private static final SecureRandom RANDOM = new SecureRandom();

 @Override @Transactional
 public UUID create(String name, String description) {
  validate(name, "ACTIVE");
  return dsl.insertInto(MACHINE).set(MACHINE.NAME, name).set(MACHINE.DESCRIPTION, description).returning(MACHINE.ID).fetchSingle().getId();
 }
 @Override @Transactional
 public void update(UUID id, String name, String description, String status) {
  validate(name, status);
  if (dsl.update(MACHINE).set(MACHINE.NAME, name).set(MACHINE.DESCRIPTION, description).set(MACHINE.STATUS, status)
   .set(MACHINE.UPDATED_AT, OffsetDateTime.now(clock)).where(MACHINE.ID.eq(id)).execute() == 0) throw new MachineNotFoundException(id);
 }
 private void validate(String name, String status) {
  if (name == null || name.isBlank() || name.length() > 100 || !("ACTIVE".equals(status) || "DISABLED".equals(status)))
   throw new IllegalArgumentException("invalid machine name or status");
 }
 @Override @Transactional(readOnly = true)
 public List<Machine> list() {
  return dsl.select(MACHINE.ID, MACHINE.NAME, MACHINE.DESCRIPTION, MACHINE.STATUS, MACHINE.CREATED_AT).from(MACHINE).orderBy(MACHINE.NAME)
   .fetch(r -> new Machine(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
 }
 @Override @Transactional(readOnly = true)
 public Optional<Machine> find(UUID id) {
  return dsl.select(MACHINE.ID, MACHINE.NAME, MACHINE.DESCRIPTION, MACHINE.STATUS, MACHINE.CREATED_AT).from(MACHINE).where(MACHINE.ID.eq(id))
   .fetchOptional(r -> new Machine(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
 }
 @Override @Transactional
 public IssuedToken issueToken(UUID id, Duration ttl) {
  if (ttl != null && (ttl.isZero() || ttl.isNegative())) throw new IllegalArgumentException("ttl must be positive");
  find(id).orElseThrow(() -> new MachineNotFoundException(id));
  byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes);
  String token = "omnm_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  OffsetDateTime expires = ttl == null ? null : OffsetDateTime.now(clock).plus(ttl);
  UUID credential = dsl.insertInto(MACHINE_CREDENTIAL).set(MACHINE_CREDENTIAL.MACHINE_ID, id).set(MACHINE_CREDENTIAL.TOKEN_HASH, TokenHasher.sha256(token))
   .set(MACHINE_CREDENTIAL.EXPIRES_AT, expires).returning(MACHINE_CREDENTIAL.ID).fetchSingle().getId();
  return new IssuedToken(credential, token, expires);
 }
 @Override @Transactional(readOnly = true)
 public List<TokenSummary> listTokens(UUID id) {
  find(id).orElseThrow(() -> new MachineNotFoundException(id));
  return dsl.select(MACHINE_CREDENTIAL.ID, MACHINE_CREDENTIAL.CREATED_AT, MACHINE_CREDENTIAL.EXPIRES_AT, MACHINE_CREDENTIAL.REVOKED_AT)
   .from(MACHINE_CREDENTIAL).where(MACHINE_CREDENTIAL.MACHINE_ID.eq(id)).orderBy(MACHINE_CREDENTIAL.CREATED_AT.desc(), MACHINE_CREDENTIAL.ID)
   .fetch(r -> new TokenSummary(r.value1(), r.value2(), r.value3(), r.value4()));
 }
 @Override @Transactional
 public void revokeToken(UUID id) {
  if (dsl.update(MACHINE_CREDENTIAL).set(MACHINE_CREDENTIAL.REVOKED_AT, DSL.coalesce(MACHINE_CREDENTIAL.REVOKED_AT, OffsetDateTime.now(clock)))
   .where(MACHINE_CREDENTIAL.ID.eq(id)).execute() == 0) throw new CredentialNotFoundException(id);
 }
 @Override @Transactional(readOnly = true)
 public Optional<Machine> authenticate(String token) {
  if (token == null || !token.startsWith("omnm_")) return Optional.empty();
  OffsetDateTime now = OffsetDateTime.now(clock);
  return dsl.select(MACHINE.ID, MACHINE.NAME, MACHINE.DESCRIPTION, MACHINE.STATUS, MACHINE.CREATED_AT).from(MACHINE)
   .join(MACHINE_CREDENTIAL).on(MACHINE_CREDENTIAL.MACHINE_ID.eq(MACHINE.ID))
   .where(MACHINE_CREDENTIAL.TOKEN_HASH.eq(TokenHasher.sha256(token))).and(MACHINE.STATUS.eq("ACTIVE"))
   .and(MACHINE_CREDENTIAL.REVOKED_AT.isNull()).and(MACHINE_CREDENTIAL.EXPIRES_AT.isNull().or(MACHINE_CREDENTIAL.EXPIRES_AT.gt(now)))
   .fetchOptional(r -> new Machine(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
 }
}
