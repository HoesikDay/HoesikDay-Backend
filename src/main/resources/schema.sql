-- JPA 어노테이션으로 표현할 수 없는 스키마 정의.
-- Hibernate가 테이블을 만든 뒤 실행되며(spring.jpa.defer-datasource-initialization=true),
-- 애플리케이션을 시작할 때마다 실행되므로 반드시 여러 번 실행해도 안전하게(IF NOT EXISTS) 작성한다.

-- 같은 회식에 같은 날짜 후보는 하나만. 삭제된(soft delete) 후보는 제외해 같은 날짜를 다시 추가할 수 있게 한다.
CREATE UNIQUE INDEX IF NOT EXISTS uk_date_options_room_id_date
    ON date_options (room_id, date)
    WHERE deleted_at IS NULL;
