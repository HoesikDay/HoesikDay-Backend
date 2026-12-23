# 부하 테스트 (이동 시간 API 기준값)

장소 후보별 이동 시간 API의 **동기 계산 기준값**입니다. 나중에 Redis 캐시·Kafka 미리 계산을 붙인 뒤 같은 스크립트로 비교합니다.

> 기준값(873 req/s·p95 38ms)은 우리 추정만 계산하던 때(#38) 값입니다. 지금은 확정 전 회식이 카카오를 부르므로, 같은 조건으로 재려면 2번 실행 인자에 `--kakao-map.daily-limit.travel-time=0`을 더하세요(카카오를 부르지 않고 추정으로 나옵니다). 그대로 돌리면 처음 한 번 후보 10 × 11건 정도를 부르고(하루 한도에서 셈), 그 뒤로는 캐시를 씁니다.

1. 로컬 DB에 역·지하철 구간을 적재합니다 ([data-loading.md](data-loading.md)).
2. SQL 로그를 끄고 서버를 켭니다. 기본 설정은 SQL과 바인딩 값을 모두 찍어 응답 시간이 크게 늘어납니다.
   ```bash
   ./gradlew bootRun --args='--logging.level.org.hibernate.SQL=warn --logging.level.org.hibernate.orm.jdbc.bind=warn'
   ```
3. k6를 실행합니다 (설치하지 않았으면 Docker). `VUS`(동시 사용자, 기본 20), `DURATION`(기본 30s)으로 바꿀 수 있습니다.
   ```bash
   docker run --rm -i -e BASE_URL=http://host.docker.internal:8080 grafana/k6 run - < perf/venue-travel-times.js
   ```

- `setup`이 실제 API로 데이터를 만듭니다: 집 근처역이 서로 다른 사용자 10명 → 회식 1개(회사 테헤란로 152) → 9명 참여 → 서울 곳곳의 역에 장소 후보 10개(직접 입력). 회식 만들기·참여가 행안부 좌표 API를 부르므로 `.env`에 `JUSO_COORD_API_KEY`가 있어야 합니다.
- 만든 사용자·회식(이름 `부하1`~`부하10`, `부하 테스트 회식`)은 로컬 DB에 남습니다. 필요 없으면 지웁니다.

## 기준값 (2026-12-08, 동기 계산)

로컬 Windows PC 한 대에서 서버·PostgreSQL(Docker)·k6(Docker)를 함께 실행했습니다. 참여자 10명 × 후보 10개, 동시 사용자 20명, 30초.

| 항목 | 값 |
|---|---|
| 처리량 | 873 req/s (30초 동안 26,763건, 실패 0건) |
| 응답 시간 평균 / 중앙값 | 22.1ms / 19.9ms |
| p90 / p95 / p99 | 29.1ms / 38.2ms / 62.0ms |
| 최대 | 131.5ms |

요청 한 번에 다익스트라 11번(회사 1 + 참석자 10)과 DB 조회(멤버, 후보, 회사의 가까운 역)를 합니다.

#40에서 내 막차(Connection Scan 1번, 평일 연결 23만 5천 개 중 모든 후보의 막차가 나올 때까지)와 택시비를 더한 뒤 같은 조건으로 다시 쟀습니다: 838 req/s, 평균 22.6ms, p95 31.6ms, p99 43.1ms (최대 454.8ms는 첫 요청 무렵의 JIT 준비). 기준값과 차이는 측정 오차 수준입니다.
