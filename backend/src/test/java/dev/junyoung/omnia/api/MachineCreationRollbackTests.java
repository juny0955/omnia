package dev.junyoung.omnia.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.machine.Machines;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.registry.AssetAdministration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("머신 생성 트랜잭션을 관리한다")
class MachineCreationRollbackTests {
	@Autowired MockMvc mvc;
	@Autowired Machines machines;
	@Autowired AdminTokenStore tokens;
	@MockitoSpyBean AssetAdministration assets;

	@Test
	@DisplayName("기본 자산 허용이 실패하면 머신 생성이 롤백된다")
	void rollsBackWhenGrantFails() {
		doThrow(new IllegalStateException("grant failed")).when(assets).grantDefaultAccess(any());
		assertThatThrownBy(() -> mvc.perform(post("/api/admin/machines")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue().token())
			.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"rollback-machine\"}")))
			.hasRootCauseInstanceOf(IllegalStateException.class);
		assertThat(machines.list()).noneMatch(machine -> machine.name().equals("rollback-machine"));
	}
}
