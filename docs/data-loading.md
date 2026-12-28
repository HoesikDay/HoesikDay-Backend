# 데이터 적재

음식점, 지하철역, 지하철 구간을 로컬 DB에 넣는 방법입니다. 모든 명령은 프로젝트 루트에서 실행합니다.

- 순서: 지하철 구간은 지하철역을 먼저 적재해야 합니다.
- **적재한 뒤에는 서버를 다시 실행해야** 추천 동네·이동 시간/막차에 반영됩니다.

## 음식점 데이터 적재

회식 장소 후보 추가/추천에 사용되는 서울 음식점 데이터를 `restaurants` 테이블에 적재합니다.

### 1. 원본 받기

- 공공데이터포털 [전국일반음식점표준데이터](https://www.data.go.kr/data/15096283/standard.do)에서 서울특별시 파일 `식품_일반음식점_서울특별시.csv`(CP949)를 받습니다.
- `data/restaurants/raw/` 아래에 둡니다.

### 2. 정제 (`scripts/restaurants/normalize.py`)

영업 중인 가게만 남기고 좌표를 WGS84로 바꾸고 회식에 맞지 않는 곳(카페/디저트, 분식/간편식, 영화관/구내식당 등)을 제외하고, 8개 카테고리로 분류합니다.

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

### 3. 적재

```bash
./gradlew bootRun --args='--spring.profiles.active=load-restaurants'
```

- 적재가 끝나면 서버는 자동으로 종료됩니다.
- 여러 번 실행해도 됩니다. 새 가게는 추가하고, 내용이 바뀐 가게만 갱신합니다.
- CSV에 없는 가게는 지우지 않고 폐업 처리(`closed_at`)합니다.
- 중간에 실패하면 DB는 바뀌지 않습니다.

| 옵션 | 설명 | 기본값 |
|---|---|---|
| `--restaurant.load.csv-path` | CSV 경로 | `data/restaurants/restaurants_normalized.csv` |
| `--restaurant.load.max-close-ratio` | 폐업 처리 허용 비율. 넘으면 잘못된 파일로 보고 중단 | `0.1` (10%) |

### 4. 적재 결과 확인

DB에 접속합니다 (계정, DB 이름은 `.env`의 `POSTGRES_USER`, `POSTGRES_DB`).

```bash
docker exec -it hoesikday-db psql -U <POSTGRES_USER> -d <POSTGRES_DB>
```

- **건수**: 영업 중 건수가 적재 로그의 CSV 건수와 같아야 합니다.

```sql
SELECT count(*) FILTER (WHERE closed_at IS NULL) AS active, count(*) AS total FROM restaurants;
```

- **카테고리별 건수**: 정제 스크립트 출력과 같아야 합니다.

```sql
SELECT category, count(*) FROM restaurants WHERE closed_at IS NULL GROUP BY category ORDER BY 2 DESC;
```

- **실행 이력**: 마지막 실행이 `SUCCESS`인지, 폐업 처리 건수가 예상 범위인지 확인합니다. 실패했다면 `error`에 원인이 남습니다.

```sql
SELECT id, status, inserted, updated, closed, started_at, finished_at, error
  FROM restaurant_sync_runs ORDER BY id DESC LIMIT 5;
```

- **인덱스 사용**: 실행 계획에 `idx_restaurants_location`과 `idx_restaurants_display_name_trgm`이 나와야 합니다.

```sql
EXPLAIN ANALYZE
SELECT id, display_name FROM restaurants
 WHERE closed_at IS NULL
   AND ST_DWithin(location, ST_SetSRID(ST_MakePoint(127.0364, 37.5006), 4326)::geography, 500);

EXPLAIN ANALYZE
SELECT id, display_name FROM restaurants WHERE closed_at IS NULL AND display_name ILIKE '%이자카야%';
```

## 지하철역 데이터 적재

집 근처역 선택, 역 검색, 주소의 "OO역 도보 N분", 이동 시간 계산에 쓰는 수도권(서울/경기/인천) 지하철역을 `subway_stations` 테이블에 적재합니다.

### 1. 원본 받기

- 공공데이터포털 전국도시철도역사정보표준데이터에서 `전체_도시철도역사정보_YYYYMMDD.xlsx`를 받습니다.
- `data/stations/raw/` 아래에 둡니다.

### 2. 정제 (`scripts/stations/normalize.py`)

```bash
docker run --rm -v "$(pwd):/app" -w /app python:3.13-slim \
  sh -c "pip install -q -r scripts/stations/requirements.txt && python scripts/stations/normalize.py \
    --input data/stations/raw/전체_도시철도역사정보_YYYYMMDD.xlsx \
    --output data/stations/stations_normalized.csv"
```

- 역사 주소가 서울·경기·인천인 역만 남깁니다 (1호선 충남 구간, 경춘선 강원 구간 제외).
- 노선명을 부르는 이름으로 바꿉니다 (경부선·경인선 → 1호선, 분당선·수인선 → 수인분당선 등). 원본은 법정 노선(선로) 기준이라, 경원선은 용산~왕십리를 경의중앙선, 청량리부터를 1호선으로 나눕니다(`LINE_BY_STATION`).

### 3. 적재

```bash
./gradlew bootRun --args='--spring.profiles.active=load-stations'
```

- CSV 경로 기본값은 `data/stations/stations_normalized.csv`이고, `--station.load.csv-path=<경로>`로 바꿀 수 있습니다.
- (역 이름, 호선)이 같으면 같은 역입니다. 새 역은 추가하고, 이미 있는 역은 **지역/좌표/역 코드가 바뀐 경우에만** 갱신하므로 역 ID가 유지됩니다.

### 4. 적재 결과 확인

```sql
SELECT line, count(*) FROM subway_stations GROUP BY line ORDER BY line;

-- 이름이 같은 다른 역은 지역으로 구분된다
SELECT name, line, region FROM subway_stations WHERE name = '양평';
```

## 지하철 구간 적재

역 사이 이동 시간과 환승을 `subway_edges`에, 막차 계산용 평일/휴일 열차 연결을 `train_connections`에 넣습니다.
**지하철역을 먼저 적재해야 합니다**

```bash
./gradlew bootRun --args='--spring.profiles.active=load-subway-edges'
```

### 1. 데이터 받기: KRIC → `data/kric/{weekday|holiday}/{노선 코드}.json`

위 명령을 실행하면 노선별 역 목록과 평일/휴일 시각표를 받아 파일로 저장합니다. `.env`에 `KRIC_API_KEY`가 있어야 합니다.

- 처음에는 요일마다 10분쯤 걸립니다. 중간에 실패하면 다시 실행하세요. 받지 못한 노선부터 이어서 받습니다.
- 이미 받은 노선은 저장된 파일을 씁니다. 새로 받으려면 `--subway.load.refresh=true`를 붙입니다.
- 토요일은 휴일 시각표를, 휴일 시각표가 없는 2호선은 평일 시각표를 씁니다.

### 2. 적재

시각표를 다 받으면 이어서 DB에 넣습니다. 기존 구간과 열차 연결은 모두 지우고 새로 넣습니다.

| 데이터 | 만드는 방법 | 코드 |
|---|---|---|
| 역 사이 이동 시간 | 열차들이 실제로 걸린 시간의 중앙값 | `RideEdgeBuilder` |
| 2호선 지선 이동 시간 | 시각표가 없어 역 사이 거리로 추정 | `EstimatedRideEdges` |
| 환승 시간 | 모든 환승에 4분 적용 (`--subway.load.transfer-minutes`) | `SubwayEdgeLoader` |
| 막차용 열차 연결 | 열차별 출발·도착 시각 | `TrainConnectionBuilder` |

**모르는 역이 나오면 DB를 바꾸지 않고 멈춥니다.** 새로 생겼거나 이름이 바뀐 역이므로, 지하철역을 다시 적재하거나 `KricStationMatcher`의 별칭/제외 표를 고칩니다.

### 3. 적재 결과 확인

로그에서 노선마다 `구간 N개, 이어진 역 M/K개`, 요일마다 `열차 연결 N개 (운행 M개)`를 확인합니다.

```sql
-- 역삼 → 강남 (2호선)
SELECT f.name, t.name, e.minutes
  FROM subway_edges e
  JOIN subway_stations f ON f.id = e.from_station_id
  JOIN subway_stations t ON t.id = e.to_station_id
 WHERE e.kind = 'RIDE' AND f.name = '역삼' AND f.line = '2호선';
```

### 정제 스크립트 테스트

requirements를 설치한 뒤 실행합니다.

```bash
python -m unittest discover -s scripts/restaurants -v
```

Python 없이 Docker로 실행하려면:

```bash
docker run --rm -v "$(pwd):/app" -w /app python:3.13-slim \
  sh -c "pip install -q -r scripts/restaurants/requirements.txt && python -m unittest discover -s scripts/restaurants -v"
```
