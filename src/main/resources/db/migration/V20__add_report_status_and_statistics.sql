-- 리포트 생성 상태와 통계를 reports 한 행에 저장한다

-- 1. 쓰지 않게 된 자식 테이블 삭제
DROP TABLE popular_scenes;
DROP TABLE reaction_stats;
DROP TABLE reaction_timelines;

-- 2. 상태, 통계 컬럼 추가
ALTER TABLE reports
    ADD COLUMN status VARCHAR(20) NOT NULL,
    ADD COLUMN total_reaction_count INTEGER,
    ADD COLUMN reaction_statistics JSONB,
    ADD COLUMN popular_scenes JSONB,
    ADD COLUMN reaction_timeline JSONB,
    ALTER COLUMN total_participants DROP NOT NULL,
    ALTER COLUMN chat_count DROP NOT NULL,
    DROP COLUMN top_reaction_type;

-- 3. 상태 값의 범위와 COMPLETE면 집계 값이 모두 있다는 규칙을 DB에서도 보장한다
ALTER TABLE reports
    ADD CONSTRAINT ck_reports_status
        CHECK (status IN ('GENERATING', 'COMPLETED', 'FAILED')),
    ADD CONSTRAINT ck_reports_completed_values
        CHECK (status <> 'COMPLETED'
            OR (total_participants IS NOT NULL
                AND chat_count IS NOT NULL
                AND total_reaction_count IS NOT NULL
                AND reaction_statistics IS NOT NULL
                AND popular_scenes IS NOT NULL
                AND reaction_timeline IS NOT NULL));