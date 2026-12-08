-- JPA 어노테이션으로 표현할 수 없는 스키마 정의.
-- Hibernate가 테이블을 만든 뒤 실행되며(spring.jpa.defer-datasource-initialization=true),
-- 애플리케이션을 시작할 때마다 실행되므로 반드시 여러 번 실행해도 안전하게(IF NOT EXISTS) 작성한다.

-- 같은 회식에 같은 날짜 후보는 하나만. 삭제된(soft delete) 후보는 제외해 같은 날짜를 다시 추가할 수 있게 한다.
CREATE UNIQUE INDEX IF NOT EXISTS uk_date_options_room_id_date
    ON date_options (room_id, date)
    WHERE deleted_at IS NULL;

-- 같은 회식에 같은 음식점 후보는 하나만 (검색으로 고른 가게). 직접 입력(restaurant_id 없음)과 삭제한 후보는 제외한다.
CREATE UNIQUE INDEX IF NOT EXISTS uk_venue_candidates_room_id_restaurant_id
    ON venue_candidates (room_id, restaurant_id)
    WHERE deleted_at IS NULL AND restaurant_id IS NOT NULL;

-- 회식 진행 상태(진행 중·확정·완료)는 확정 날짜로 계산하므로(RoomProgress) 쓰지 않던 rooms.status 컬럼을 지운다 (#28).
-- ddl-auto: update는 엔티티에서 뺀 컬럼을 지우지 않는다. NOT NULL 기본값 컬럼이라 남겨 둬도 저장은 되지만 헷갈리지 않게 정리한다.
ALTER TABLE rooms DROP COLUMN IF EXISTS status;

-- 아래 인덱스에 필요한 postgis, pg_trgm 확장은 docker/db/init/01-extensions.sql에서 설치한다.

-- 주변 가게 조회(ST_DWithin 반경 검색, 거리순 정렬)용 공간 인덱스
CREATE INDEX IF NOT EXISTS idx_restaurants_location
    ON restaurants USING GIST (location);

-- 가장 가까운 역 찾기(가게·집·회사 좌표 기준 KNN 정렬 <->)용 공간 인덱스
CREATE INDEX IF NOT EXISTS idx_subway_stations_location
    ON subway_stations USING GIST (location);

-- 가게 이름 부분 검색(ILIKE '%키워드%')용 trigram 인덱스
CREATE INDEX IF NOT EXISTS idx_restaurants_display_name_trgm
    ON restaurants USING GIN (display_name gin_trgm_ops);

-- 쓰지 않던 막차 테이블(방향·행선지별 막차 시각)을 지운다 (#40). 막차는 열차 연결(train_connections)로 계산한다.
-- ddl-auto: update는 엔티티에서 뺀 테이블을 지우지 않는다.
DROP TABLE IF EXISTS last_trains;
