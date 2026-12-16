# 화면 CSS 규칙

화면 전용 스타일은 해당 화면 폴더의 CSS 파일에 작성하고 화면 컴포넌트에서 import한다. 공통 토큰과 공통 클래스는 `src/styles/global.css`에 있으며, 화면별 작업에서 수정하지 않는다. 기존 색상과 타이포그래피를 사용한다.

페이지는 `PageHeader` 다음에 필터와 내용을 배치한다. 공통 클래스: `filter-toolbar`(필터 줄), `dense-row`(목록 행), `summary-number`(요약 숫자), `card-grid`(2열 카드), `content-with-aside`(본문과 정보 열). 두 그리드는 모바일에서 1열이다.
