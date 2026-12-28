## 회식날 (HoesikDay) Backend

[![CI](https://github.com/HoesikDay/HoesikDay-Backend/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/HoesikDay/HoesikDay-Backend/actions/workflows/ci.yml)

회식 날짜와 장소를 투표로 정하고 확정한 뒤에는 가는 길, 막차, 택시비까지 알려주는 서비스 "회식날"의 백엔드 API 서버

### 주요 기능
- **회식 만들기/초대**: 로그인 없이 기기 토큰으로 식별하고 초대 링크로 참여
- **날짜/장소 투표**: 공식 회식과 번개에 따라 다른 권한, 익명 투표, 필수 참석자
- **장소 추천**: 서울 음식점 검색, 참석자들의 귀가 시간으로 고르는 추천 동네
- **이동 정보**: 후보별 이동 시간과 막차, 확정한 장소까지 가는 길, 귀가 택시비
- **실시간·알림**: 회식방 실시간 반영(SSE), 확정/시작 3시간 전 웹 푸시

### 기술 스택

| 구분 | 사용 기술 |
|---|---|
| 언어/프레임워크 | Java 25, Spring Boot 4.2, Spring Security, Spring Data JPA |
| DB | PostgreSQL 17, PostGIS, pg_trgm |
| 캐시 | Redis |
| 메시지 | Kafka |
| 모니터링 | Actuator, Prometheus, Grafana |
| 테스트 | JUnit, Testcontainers |
| 외부 API | 행정안전부 도로명주소, 카카오맵, 카카오모빌리티, 한국천문연구원 특일정보, 국가철도공단 |

### 시작하기
1. 프로젝트 루트에 `.env`를 생성합니다. DB 값은 원하는 값으로 정하고, 외부 API 키는 [환경변수](#환경변수)를 봅니다.
   ```properties
   POSTGRES_DB=hoesikday
   POSTGRES_USER=hoesikday
   POSTGRES_PASSWORD=hoesikday
   JUSO_SEARCH_API_KEY=
   JUSO_COORD_API_KEY=
   ```
2. DB, Redis, Kafka를 실행합니다.
   ```bash
   docker compose up -d
   ```
3. 서버를 실행합니다.
   ```bash
   ./gradlew bootRun
   ```
4. http://localhost:8080/swagger-ui.html 에서 API를 확인합니다.

음식점 검색, 역 검색, 이동 시간, 추천 동네는 데이터를 넣어야 조회할 수 있습니다. [데이터 적재](docs/data-loading.md)를 따라 하세요.

> **`type "geography" does not exist` 오류가 나면** DB 볼륨을 다시 만듭니다. `postgis`, `pg_trgm` 확장을 설치하는 스크립트(`docker/db/init/01-extensions.sql`)는 볼륨을 처음 만들 때만 실행되기 때문입니다. **로컬 DB 데이터는 모두 지워집니다.**
> ```bash
> docker compose down -v && docker compose up -d
> ```

### 환경변수

docker compose와 Spring 서버가 모두 프로젝트 루트의 `.env`를 읽습니다. 같은 이름의 환경변수가 있으면 서버는 환경변수를 우선합니다. **`.env`는 커밋하지 않습니다.**

| 변수 | 용도 |
|---|---|
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | 로컬 DB 이름과 계정 |
| `DB_HOST`, `DB_PORT` | DB 주소 (기본 `localhost:5432`) |
| `REDIS_PASSWORD` | Redis 비밀번호. 로컬은 적지 않아도 되고(기본값 사용), 배포할 때는 반드시 설정 |
| `REDIS_HOST`, `REDIS_PORT` | Redis 주소 (기본 `localhost:6379`) |
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka 주소 (기본 `localhost:9092`) |
| `JUSO_SEARCH_API_KEY` | 주소 검색 ([행안부](https://business.juso.go.kr) 도로명주소 검색 API) |
| `JUSO_COORD_API_KEY` | 주소 → 좌표 (행안부 좌표제공 검색 API) | 
| `KAKAO_REST_API_KEY` | 가는 길, 이동 시간, 택시비 ([카카오](https://developers.kakao.com) **REST API 키**, 어드민 키 아님) | 
| `DATA_GO_KR_SERVICE_KEY` | 공휴일 갱신 ([공공데이터포털](https://www.data.go.kr) "한국천문연구원_특일 정보") | 
| `KRIC_API_KEY` | 지하철 구간 적재 ([국가철도공단](https://data.kric.go.kr)) | 
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` | 웹 푸시 알림 | 
| `FRONTEND_ORIGIN` | CORS를 허용할 프론트 주소 (여러 개면 쉼표로 구분) |


### API 문서 (Swagger)

- 화면: http://localhost:8080/swagger-ui.html (`/swagger-ui/index.html`로 이동)
- OpenAPI JSON: http://localhost:8080/v3/api-docs

**사용자**

| API | 설명 |
|---|---|
| `POST /api/users` | 사용자 생성, 기기 토큰 발급 |
| `GET /api/users/me` | 내 정보 조회 |
| `PATCH /api/users/me` | 내 정보 수정 |

**회식**

| API | 설명 |
|---|---|
| `POST /api/rooms` | 회식 만들기 |
| `GET /api/rooms` | 내 회식 목록 |
| `GET /api/rooms/{roomId}` | 회식 상세 |
| `PATCH /api/rooms/{roomId}` | 회식 설정 변경 (방장) |
| `DELETE /api/rooms/{roomId}` | 회식 삭제 (방장) |
| `GET /api/rooms/invite/{code}`| 초대 미리보기 |
| `POST /api/rooms/invite/{code}/members` | 초대 링크로 참여 |
| `PATCH /api/rooms/{roomId}/members/me` | 이 회식의 내 회사·술·참석 변경 |
| `DELETE /api/rooms/{roomId}/members/me` | 회식방 나가기 |
| `PATCH /api/rooms/{roomId}/members/{memberId}/required` | 필수 멤버 지정·해제 (방장) |
| `GET /api/rooms/{roomId}/events` | 회식방 실시간 구독 (SSE) |

**날짜 투표**

| API | 설명 |
|---|---|
| `GET /api/rooms/{roomId}/date-options` | 날짜 후보와 투표 현황 |
| `POST /api/rooms/{roomId}/date-options` | 날짜 후보 추가 |
| `DELETE /api/rooms/{roomId}/date-options/{dateOptionId}` | 날짜 후보 삭제 |
| `PUT /api/rooms/{roomId}/date-options/{dateOptionId}/votes/me` | 날짜 투표 |
| `DELETE /api/rooms/{roomId}/date-options/{dateOptionId}/votes/me` | 날짜 투표 취소 |
| `GET /api/rooms/{roomId}/date-options/{dateOptionId}/non-voters` | 미응답 멤버 |

**장소 투표**

| API | 설명 |
|---|---|
| `GET /api/rooms/{roomId}/venue-candidates` | 장소 후보와 투표 현황 |
| `POST /api/rooms/{roomId}/venue-candidates` | 장소 후보 추가 |
| `DELETE /api/rooms/{roomId}/venue-candidates/{candidateId}` | 장소 후보 삭제 |
| `PUT /api/rooms/{roomId}/venue-candidates/{candidateId}/votes/me` | 장소 투표 |
| `DELETE /api/rooms/{roomId}/venue-candidates/{candidateId}/votes/me` | 장소 투표 취소 |
| `GET /api/rooms/{roomId}/venue-candidates/travel-times` | 후보별 이동 시간과 내 막차 |
| `GET /api/rooms/{roomId}/restaurants` | 음식점 검색 |
| `GET /api/rooms/{roomId}/areas` | 추천 동네 |
| `GET /api/rooms/{roomId}/areas/{stationId}/restaurants` | 추천 동네의 음식점 |

**확정**

| API | 설명 |
|---|---|
| `PUT /api/rooms/{roomId}/confirmation` | 날짜·장소 확정, 바꾸기 (방장) |
| `DELETE /api/rooms/{roomId}/confirmation` | 확정 취소 (방장) |
| `GET /api/rooms/{roomId}/routes` | 확정 장소·집까지 가는 길, 귀가 택시비 |

**검색·달력**

| API | 설명 |
|---|---|
| `GET /api/addresses`| 주소 검색 |
| `GET /api/addresses/nearest-station` | 고른 주소의 가까운 역 |
| `GET /api/stations`| 지하철역 검색 |
| `GET /api/restaurants`| 음식점 검색 (회식 만들기 단계) |
| `GET /api/holidays`| 기간 안의 공휴일 |

**알림**

| API | 설명 |
|---|---|
| `GET /api/push/public-key` | 웹 푸시 공개키 |
| `PUT /api/push/subscription` | 알림 켜기 |
| `DELETE /api/push/subscription` | 알림 끄기 |

### 테스트

```bash
./gradlew test                                        # 전체
./gradlew test --tests "*DateOptionControllerTest"    # 특정 테스트만
```

- **Docker가 실행 중이어야 합니다.** DB를 쓰는 테스트는 Testcontainers로 로컬 DB와 같은 PostGIS, Redis, Kafka 이미지를 띄워 실행하고 끝나면 컨테이너를 지웁니다. 로컬 DB, Redis, Kafka(`docker compose`)는 켜 둘 필요가 없고 테스트가 로컬 데이터를 건드리지 않습니다.
- 공용 컨테이너 설정은 `TestcontainersConfiguration`입니다. DB가 필요한 테스트는 `@SpringBootTest`에 `@Import(TestcontainersConfiguration.class)`를 붙입니다.

### 문서

| 문서 | 내용 |
|---|---|
| [도메인 규칙](docs/domain-rules.md) | 회사/집 정보, 권한, 투표, 확정, 실시간 반영, 알림 |
| [데이터 적재](docs/data-loading.md) | 음식점, 지하철역, 지하철 구간 |
| [부하 테스트](docs/load-test.md) | 실행 방법과 기준값 |
| [모니터링](docs/monitoring.md) | 실행 방법, 지표 추가와 배포 시 주의사항 |
| [배포](docs/deployment.md) | 배포, 되돌리기, 서버 처음 설정 |
| [CLAUDE.md](CLAUDE.md) | 코드 컨벤션과 작업 규칙 |
