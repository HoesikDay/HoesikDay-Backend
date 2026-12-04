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
  - CSV에 있는 가게: 1,000건 단위 batch로 추가하거나 갱신합니다(`ON CONFLICT (license_no) DO UPDATE`). 여러 번 실행해도 중복이 생기지 않고, 폐업 처리됐던 가게가 다시 나타나면 영업 중으로 되돌립니다.
  - CSV에 없는 영업 중 가게: `closed_at`을 기록해 **폐업 처리**합니다. 장소 후보(`venue_candidates`)가 참조할 수 있어 행을 지우지 않습니다.
    - JPA 조회에서는 `@SQLRestriction("closed_at IS NULL")`로 폐업 가게가 자동으로 빠지고, 장소 후보의 `restaurant`는 null이 됩니다.
    - **네이티브 SQL**(PostGIS 반경 조회 등)에는 이 조건이 붙지 않으므로 `closed_at IS NULL`을 직접 넣어야 합니다.
- 전체를 한 트랜잭션으로 적재하므로 중간에 실패하면 아무것도 바뀌지 않습니다.
- 폐업 처리 대상이 영업 중 가게의 10%를 넘으면 잘못된 파일로 보고 적재를 중단합니다(전체 롤백). 의도한 경우라면 `--restaurant.load.max-close-ratio=<0~1>`로 허용 비율을 올리세요.
- 실행마다 `restaurant_sync_runs`에 결과(추가·갱신·폐업 건수, 성공/실패와 오류 내용)가 남습니다.
- 로그에 추가·갱신·영업 재개·폐업 건수, 테이블의 영업 중/전체 건수, 카테고리별 건수, 소요 시간이 나옵니다.
