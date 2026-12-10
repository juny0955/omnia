package dev.junyoung.omnia.mcp.internal;

import java.util.Map;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

@Component
public class InboxTools {

	@McpTool(
		name = "inbox_submit",
		description = """
			수집한 정보를 Omnia Inbox에 제출한다.
			
			사용 대상:
			- 새롭게 학습한 지식
			- 보존할 가치가 있는 정보
			- 트러블 슈팅
			- 조사 결과, 기술적 발견, 메모 및 기록
			
			제출 규칙:
			- 본문은 일반 텍스트 또는 Markdown으로 작성한다.
			- 확인된 사실과 추측을 명확히 구분한다.
			- 출처가 있다면 메타데이터에 포함한다.
			- 인증 정보 및 비밀 키는 제출하지 않는다.
			
			처리 결과:
			- 제출된 항목은 PENDING 상태로 저장된다.
			- Curator의 검토를 거쳐 지식으로 반영된다.
			- 기존 지식은 직접 수정하지 않는다.
			- 중복 호출 시 별개의 항목이 생성된다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = false,
			destructiveHint = false,
			idempotentHint = false,
			openWorldHint = false))
	public InboxSubmitResult inboxSubmit(
		@McpToolParam(
			description = "보존할 정보의 본문. 일반 텍스트 또는 Markdown으로 작성한다."
		) String content,
		@McpToolParam(
			description = "본문의 내용을 대표하는 간결한 제목. 제목이 없는 경우 생략할 수 있다.",
			required = false
		) String title,
		@McpToolParam(
			description = "본문 형식. 허용값은 TEXT, MARKDOWN이며 생략하면 TEXT로 처리한다.",
			required = false
		) String contentType,
		@McpToolParam(
			description = "출처 URL, 문서명 등 본문과 관련된 부가 정보를 키-값 형태로 제공한다.",
			required = false
		) Map<String, Object> metadata) {
		throw new UnsupportedOperationException("inbox_submit은 아직 구현되지 않았다");
	}
}
