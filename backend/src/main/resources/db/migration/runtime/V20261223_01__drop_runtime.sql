-- Runtime 실행기·스케줄러를 제거했으므로 프로필·스케줄·실행 이력을 백업 없이 폐기한다. 다른 스키마와는 FK가 없다.
DROP SCHEMA IF EXISTS runtime CASCADE;
