package dev.junyoung.omnia.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import com.jayway.jsonpath.JsonPath;
import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class AgentSyncApiTests {
 @Autowired MockMvc mvc;
 @Autowired AgentAdministration agents;
 @Autowired AdminTokenStore tokens;

 @Test
 @DisplayName("허용된 최신 자산과 신원을 조회한다")
 void readsAssets() throws Exception {
  UUID agent = agents.createAgent("sync-agent", null, Set.of());
  String auth = "Bearer " + agents.issueToken(agent, null).token();
  String admin = "Bearer " + tokens.issue().token();
  String body = "{\"type\":\"SKILL\",\"name\":\"sample\",\"target\":\"COMMON\",\"files\":[{\"path\":\"SKILL.md\",\"content\":\"one\"}]}";
  String response = mvc.perform(post("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
  String id = JsonPath.read(response, "$.id");
  mvc.perform(get("/api/agent/assets/" + id).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNotFound());
  mvc.perform(get("/api/agent/assets/" + UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNotFound());
  mvc.perform(put("/api/admin/assets/" + id + "/access/" + agent).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isNoContent());
  mvc.perform(post("/api/admin/assets/" + id + "/versions").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON).content("{\"files\":[{\"path\":\"SKILL.md\",\"content\":\"two\"}]}" )).andExpect(status().isCreated());
  mvc.perform(get("/api/agent/me").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(agent.toString())).andExpect(jsonPath("$.name").value("sync-agent"));
  mvc.perform(get("/api/agent/assets").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(id)).andExpect(jsonPath("$[0].version").value(2)).andExpect(jsonPath("$[0].description").doesNotExist());
  mvc.perform(get("/api/agent/assets/" + id).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$.files[0].content").value("two"));
  mvc.perform(get("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isForbidden());
 }

 @Test
 @DisplayName("에이전트 토큰만 허용한다")
 void rejectsOtherTokens() throws Exception {
  for (String path : new String[] {"/api/agent/me", "/api/agent/assets", "/api/agent/assets/" + UUID.randomUUID()}) {
   mvc.perform(get(path)).andExpect(status().isUnauthorized());
   mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer omn_unknown")).andExpect(status().isUnauthorized());
   mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue().token())).andExpect(status().isForbidden());
  }
 }
}
