package dev.junyoung.omnia.curation.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.administration.InstructionView;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("도메인별 지침 버전")
class InstructionServiceTests {

	static final InstructionDomain KNOWLEDGE = InstructionDomain.KNOWLEDGE;

	@Autowired
	InstructionService service;

	@Autowired
	PromptTemplates templates;

	@Autowired
	JdbcClient jdbc;

	private int rows() {
		return jdbc.sql("SELECT count(*) FROM curation.instruction WHERE domain = 'KNOWLEDGE'")
			.query(Integer.class).single();
	}

	@Test
	@DisplayName("고친 적이 없으면 코드의 기본 지침을 쓴다")
	void usesDefaultInitially() {
		InstructionView view = service.current(KNOWLEDGE);

		assertThat(view.usesDefault()).isTrue();
		assertThat(view.version()).isNull();
		assertThat(view.body()).isEqualTo(templates.defaultInstruction(KNOWLEDGE));
		assertThat(rows()).isZero();
	}

	@Test
	@DisplayName("고칠 때마다 새 버전으로 쌓고 가장 높은 버전이 현재 지침이다")
	void stacksVersions() {
		InstructionView first = service.update(KNOWLEDGE, "  첫 지침  ");
		InstructionView second = service.update(KNOWLEDGE, "둘째 지침");

		assertThat(first.version()).isEqualTo(1);
		assertThat(first.body()).isEqualTo("첫 지침");
		assertThat(second.version()).isEqualTo(2);
		assertThat(service.current(KNOWLEDGE)).satisfies(v -> {
			assertThat(v.version()).isEqualTo(2);
			assertThat(v.body()).isEqualTo("둘째 지침");
			assertThat(v.usesDefault()).isFalse();
		});
		assertThat(rows()).isEqualTo(2);
	}

	@Test
	@DisplayName("기본값으로 복원하면 기본 지침을 쓰고 이력은 남으며 이후 수정은 다음 버전이 된다")
	void restoresDefault() {
		service.update(KNOWLEDGE, "고친 지침");

		InstructionView restored = service.restore(KNOWLEDGE);

		assertThat(restored.usesDefault()).isTrue();
		assertThat(restored.version()).isNull();
		assertThat(restored.body()).isEqualTo(templates.defaultInstruction(KNOWLEDGE));
		assertThat(service.current(KNOWLEDGE).usesDefault()).isTrue();
		assertThat(rows()).isEqualTo(2);
		assertThat(service.update(KNOWLEDGE, "다시 고침").version()).isEqualTo(3);
	}

	@Test
	@DisplayName("이미 기본 지침이면 복원해도 버전을 쌓지 않는다")
	void restoreIsNoOpWhenDefault() {
		service.restore(KNOWLEDGE);
		assertThat(rows()).isZero();

		service.update(KNOWLEDGE, "고침");
		service.restore(KNOWLEDGE);
		service.restore(KNOWLEDGE);

		assertThat(rows()).isEqualTo(2);
	}

	@Test
	@DisplayName("비었거나 너무 긴 본문은 거부한다")
	void rejectsInvalidBody() {
		assertThatThrownBy(() -> service.update(KNOWLEDGE, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.update(KNOWLEDGE, "  ")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.update(KNOWLEDGE, "가".repeat(InstructionService.BODY_MAX + 1)))
			.isInstanceOf(IllegalArgumentException.class);

		assertThat(rows()).isZero();
	}
}
