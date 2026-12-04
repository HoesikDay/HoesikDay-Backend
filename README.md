# HoesikDay-Backend

## 로컬 DB

```bash
docker compose up -d
```

- PostGIS 이미지(`postgis/postgis:17-3.5`)를 쓰고, 처음 볼륨을 만들 때 `docker/db/init/01-extensions.sql`이 `postgis`, `pg_trgm` 확장을 설치합니다.
- 초기화 스크립트는 **볼륨을 처음 만들 때만** 실행됩니다. 확장이 없다는 오류(`type "geography" does not exist`)가 나면 볼륨을 다시 만드세요. 로컬 DB 데이터는 모두 지워집니다.
  ```bash
  docker compose down -v && docker compose up -d
  ```

## 테스트

```bash
./gradlew test
```

- **Docker가 실행 중이어야 합니다.** DB를 쓰는 테스트는 Testcontainers로 로컬 DB와 같은 PostGIS 이미지(`postgis/postgis:17-3.5`)를 띄워 실행하고, 끝나면 컨테이너를 지웁니다. 로컬 DB(`docker compose`)는 켜 둘 필요가 없고, 테스트가 로컬 DB 데이터를 건드리지 않습니다.
- 공용 컨테이너 설정은 `TestcontainersConfiguration`입니다. DB가 필요한 테스트는 `@SpringBootTest`에 `@Import(TestcontainersConfiguration.class)`를 붙입니다.

음식점 정제 스크립트 테스트 (requirements 설치 후, 프로젝트 루트에서):

```bash
python -m unittest discover -s scripts/restaurants -v
```

Python 없이 Docker로 실행하려면:

```bash
docker run --rm -v "$(pwd):/app" -w /app python:3.13-slim \
  sh -c "pip install -q -r scripts/restaurants/requirements.txt && python -m unittest discover -s scripts/restaurants -v"
```

## 음식점 데이터 적재

회식 장소 후보 추가·추천에 쓰는 서울 음식점 데이터를 `restaurants` 테이블에 넣습니다.
원본과 정제 CSV는 용량이 커서 커밋하지 않습니다 (`data/`는 `.gitignore` 처리).

### 1. 원본 받기

- 공공데이터포털 [전국일반음식점표준데이터](https://www.data.go.kr/data/15096283/standard.do)에서 서울특별시 파일 `식품_일반음식점_서울특별시.csv`(CP949)를 받습니다.
- `data/restaurants/raw/` 아래에 둡니다.

### 2. 정제 (`scripts/restaurants/normalize.py`)

영업 중인 가게만 남기고, 좌표를 WGS84로 바꾸고, 회식에 맞지 않는 곳(카페·디저트, 분식·간편식, 영화관·구내식당 등)을 빼고, 8개 카테고리로 분류합니다.
가게 이름에서는 법인·행정 표기((주), 주식회사, (유), 유한회사, 협동조합, (한시적) 등)를 지웁니다.
규칙은 스크립트 상단 주석과 키워드 목록을 참고하세요.

Python 3.10 이상이 있으면:

```bash
pip install -r scripts/restaurants/requirements.txt
python scripts/restaurants/normalize.py \
  --input data/restaurants/raw/식품_일반음식점_서울특별시.csv \
  --output data/restaurants/restaurants_normalized.csv
```

Python 없이 Docker로 실행하려면 (프로젝트 루트에서):

```bash
docker run --rm -v "$(pwd):/app" -w /app python:3.13-slim \
  sh -c "pip install -q -r scripts/restaurants/requirements.txt && python scripts/restaurants/normalize.py \
    --input data/restaurants/raw/식품_일반음식점_서울특별시.csv \
    --output data/restaurants/restaurants_normalized.csv"
```

출력 CSV 컬럼: `license_no, name, category, road_address, longitude, latitude`
(`category`는 `RestaurantCategory` enum 이름, `road_address`는 도로명 주소이며 없으면 빈 값)

### 3. 적재

```bash
./gradlew bootRun --args='--spring.profiles.active=load-restaurants'
```

- `load-restaurants` profile일 때만 적재가 실행되고, 웹 서버 없이 적재가 끝나면 종료됩니다. profile 없이 서버를 켜면 적재하지 않습니다.
- CSV 경로 기본값은 `data/restaurants/restaurants_normalized.csv`이고, `--restaurant.load.csv-path=<경로>`로 바꿀 수 있습니다.
- 적재는 CSV 기준 **동기화**입니다.
  - CSV에 있는 가게: 새 가게는 추가하고, 이미 있는 가게는 **이름·카테고리·주소·좌표가 바뀐 경우에만** 갱신합니다(1,000건 단위 batch, `ON CONFLICT (license_no) DO UPDATE`). 여러 번 실행해도 중복이 생기지 않고, 폐업 처리됐던 가게가 다시 나타나면 영업 중으로 되돌립니다.
    - 바뀐 게 없는 가게는 DB에 보내지 않습니다. PostgreSQL은 UPDATE마다 새 행 버전을 만들어서, 같은 내용으로 전체를 갱신하면 테이블·인덱스가 커지고 조회가 느려집니다.
  - CSV에 없는 영업 중 가게: `closed_at`을 기록해 **폐업 처리**합니다. 장소 후보(`venue_candidates`)가 참조할 수 있어 행을 지우지 않습니다.
    - JPA 조회에서는 `@SQLRestriction("closed_at IS NULL")`로 폐업 가게가 자동으로 빠지고, 장소 후보의 `restaurant`는 null이 됩니다.
    - **네이티브 SQL**(PostGIS 반경 조회 등)에는 이 조건이 붙지 않으므로 `closed_at IS NULL`을 직접 넣어야 합니다.
- 전체를 한 트랜잭션으로 적재하므로 중간에 실패하면 아무것도 바뀌지 않습니다.
- 폐업 처리 대상이 영업 중 가게의 10%를 넘으면 잘못된 파일로 보고 DB에 쓰기 전에 적재를 중단합니다. 의도한 경우라면 `--restaurant.load.max-close-ratio=<0~1>`로 허용 비율을 올리세요.
- 다른 적재가 실행 중이면 기다리지 않고 실패합니다(PostgreSQL advisory lock). 앞선 적재가 끝난 뒤 다시 실행하세요.
- 실행마다 `restaurant_sync_runs`에 결과(추가·갱신·폐업 건수, 성공/실패와 오류 내용)가 남습니다. `updated`는 실제로 내용이 바뀐 가게 수입니다.
- 로그에 추가·갱신·영업 재개·변경 없음·폐업 건수, 테이블의 영업 중/전체 건수, 카테고리별 건수, 소요 시간이 나옵니다.

### 4. 적재 결과 확인

DB에 접속합니다 (계정·DB 이름은 `.env`의 `POSTGRES_USER`, `POSTGRES_DB`).

```bash
docker exec -it hoesikday-db psql -U <POSTGRES_USER> -d <POSTGRES_DB>
```

**건수**: 영업 중 건수가 적재 로그의 CSV 건수와 같아야 합니다. 같은 CSV로 적재를 다시 실행하면 건수는 그대로이고, 로그에 `추가 0건, 갱신 0건`이 나와야 합니다.

```sql
SELECT count(*) FILTER (WHERE closed_at IS NULL) AS active, count(*) AS total FROM restaurants;
```

**카테고리별 건수**: 정제 스크립트 출력과 같아야 합니다.

```sql
SELECT category, count(*) FROM restaurants WHERE closed_at IS NULL GROUP BY category ORDER BY 2 DESC;
```

**실행 이력**: 마지막 실행이 `SUCCESS`인지, 폐업 처리 건수가 예상 범위인지 봅니다. 실패했다면 `error`에 원인이 남습니다.

```sql
SELECT id, status, inserted, updated, closed, started_at, finished_at, error
  FROM restaurant_sync_runs ORDER BY id DESC LIMIT 5;
```

**인덱스 사용**: 역삼역 반경 500m 조회가 `idx_restaurants_location`(GiST)을, 이름 검색이 `idx_restaurants_display_name_trgm`을 타야 합니다.

```sql
EXPLAIN ANALYZE
SELECT id, display_name FROM restaurants
 WHERE closed_at IS NULL
   AND ST_DWithin(location, ST_SetSRID(ST_MakePoint(127.0364, 37.5006), 4326)::geography, 500);

EXPLAIN ANALYZE
SELECT id, display_name FROM restaurants WHERE closed_at IS NULL AND display_name ILIKE '%이자카야%';
```

**profile 없이 실행**: `./gradlew bootRun`으로 서버를 켰을 때 로그에 `음식점 적재`가 나오지 않아야 합니다.
