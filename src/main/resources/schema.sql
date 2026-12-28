-- JPA 어노테이션으로 표현할 수 없는 스키마 정의.
-- Hibernate가 테이블을 만든 뒤(spring.jpa.defer-datasource-initialization=true) 실행.
-- 서버를 켤 때마다 실행되므로 여러 번 실행해도 안전하게(IF NOT EXISTS) 작성 필요

-- 같은 회식에 같은 날짜 후보는 하나만 허용. 삭제한 날짜를 다시 추가할 수 있도록 삭제된 후보는 제외
CREATE UNIQUE INDEX IF NOT EXISTS uk_date_options_room_id_date
    ON date_options (room_id, date)
    WHERE deleted_at IS NULL;

-- 같은 회식에 같은 음식점 후보는 하나만 허용. 직접 입력(restaurant_id 없음)과 삭제된 후보는 제외
CREATE UNIQUE INDEX IF NOT EXISTS uk_venue_candidates_room_id_restaurant_id
    ON venue_candidates (room_id, restaurant_id)
    WHERE deleted_at IS NULL AND restaurant_id IS NOT NULL;

-- 진행 상태는 확정 날짜로 계산하므로(RoomProgress) 쓰지 않는 rooms.status 컬럼 삭제.
-- ddl-auto: update는 엔티티에서 뺀 컬럼을 지우지 않아 직접 삭제
ALTER TABLE rooms DROP COLUMN IF EXISTS status;

-- 아래 인덱스에 필요한 postgis, pg_trgm 확장은 docker/db/init/01-extensions.sql에서 설치

-- 주변 가게 조회(ST_DWithin 반경 검색, 거리순 정렬)용 공간 인덱스
CREATE INDEX IF NOT EXISTS idx_restaurants_location
    ON restaurants USING GIST (location);

-- 가장 가까운 역 찾기(가게·집·회사 좌표 기준 KNN 정렬 <->)용 공간 인덱스
CREATE INDEX IF NOT EXISTS idx_subway_stations_location
    ON subway_stations USING GIST (location);

-- 가게 이름 부분 검색(ILIKE '%키워드%')용 trigram 인덱스
CREATE INDEX IF NOT EXISTS idx_restaurants_display_name_trgm
    ON restaurants USING GIN (display_name gin_trgm_ops);

-- 막차는 열차 연결(train_connections)로 계산하므로 쓰지 않는 last_trains 테이블 삭제.
-- ddl-auto: update는 엔티티에서 뺀 테이블을 지우지 않아 직접 삭제
DROP TABLE IF EXISTS last_trains;

-- 발행 대기 중인 알림 조회용 인덱스. 대부분은 발행이 끝난 행이라 대기 중인 행만 포함
CREATE INDEX IF NOT EXISTS idx_notification_outbox_pending
    ON notification_outbox (room_id, id)
    WHERE published_at IS NULL;
