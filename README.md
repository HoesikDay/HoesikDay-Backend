# HoesikDay-Backend

## 로컬 DB

```bash
docker compose up -d
```

- 프로젝트 루트의 `.env`(커밋하지 않음)에 DB 계정과 외부 API 키를 `KEY=VALUE` 형식으로 둡니다. docker compose와 Spring 서버가 모두 이 파일을 읽습니다 (`spring.config.import: optional:file:.env[.properties]`). 같은 이름의 환경변수가 있으면 환경변수가 우선하고, 서버는 프로젝트 루트에서 실행해야 합니다. Spring은 properties 형식으로 읽으므로 **주석은 줄 맨 앞 `#`으로 따로 한 줄**에 쓰고(값 뒤에 `# 설명`을 붙이면 값에 포함됩니다), 값을 따옴표로 감싸지 않습니다.
- 프론트 주소는 `.env`의 `FRONTEND_ORIGIN`으로 정합니다(CORS, 기본값 `http://localhost:3000`, 여러 개면 쉼표로 구분).
- 행안부 도로명주소 API 승인키(business.juso.go.kr): `JUSO_SEARCH_API_KEY`(도로명주소 검색 API), `JUSO_COORD_API_KEY`(좌표제공 검색 API). 테스트는 행안부를 가짜 서버로 대신하므로 키 없이도 통과합니다.
- 국가철도공단 철도산업정보센터 서비스 키(data.kric.go.kr, 도시철도 전체노선정보·열차별 운행시각표·역사별 환승정보 활용신청, 세 API가 같은 키): `KRIC_API_KEY`. 지하철 구간을 적재할 때만 씁니다. 키에 `$`가 들어 있어 docker compose가 `variable is not set` 경고를 내지만, compose는 DB 변수만 쓰므로 무시해도 됩니다(`$$`로 바꾸면 Spring이 키를 잘못 읽습니다).
- 공공데이터포털 일반 인증키(data.go.kr, "한국천문연구원_특일 정보" 활용신청): `DATA_GO_KR_SERVICE_KEY`. Encoding 키·Decoding 키 어느 쪽이든 됩니다. 서버가 뜬 직후와 매일 새벽 4시(한국 시간)에 올해·내년 공휴일을 받아 `holidays` 테이블을 갱신합니다(키가 없거나 API가 실패하면 기존 데이터를 그대로 둡니다). 테스트와 데이터 적재 전용 실행에서는 갱신하지 않습니다(`holiday.sync.enabled=false`).
- 웹 푸시 VAPID 키: `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`(base64url), `VAPID_SUBJECT`(예: `mailto:team@example.com`). `npx web-push generate-vapid-keys`로 만듭니다. 셋 중 하나라도 없으면 알림을 보내지 않고 로그만 남기며, 공개키 API는 `publicKey: null`을 줍니다. 키를 바꾸면 기존 브라우저 구독이 모두 무효가 되므로 바꾸지 않습니다. 테스트는 `src/test/resources/application-default.yaml`의 테스트 전용 키를 씁니다.
- 카카오 REST API 키(developers.kakao.com, 앱 키의 **REST API 키**, 어드민 키 아님): `KAKAO_REST_API_KEY`. 확정 탭 가는 길과 장소 탭 이동 시간(카카오맵 대중교통 경로 조회), 확정 탭 택시비(카카오모빌리티 미래 운행 정보 길찾기, 같은 키로 따로 신청 없이 호출되고 무료 하루 5,000건)에 씁니다. 앱 관리의 **[카카오맵] > [사용 설정]**을 켜야 합니다(무료 하루 1,000건. 유료 API 설정을 하지 않으면 넘어도 요금 없이 400으로 막힙니다). 키가 없으면 가는 길 API가 503을 주고, 이동 시간·택시비는 우리 추정으로 나옵니다. 테스트는 카카오를 가짜로 대신하므로 키 없이도 통과합니다.
- PostGIS 이미지(`postgis/postgis:17-3.5`)를 쓰고, 처음 볼륨을 만들 때 `docker/db/init/01-extensions.sql`이 `postgis`, `pg_trgm` 확장을 설치합니다.
- 초기화 스크립트는 **볼륨을 처음 만들 때만** 실행됩니다. 확장이 없다는 오류(`type "geography" does not exist`)가 나면 볼륨을 다시 만드세요. 로컬 DB 데이터는 모두 지워집니다.
  ```bash
  docker compose down -v && docker compose up -d
  ```

## API 문서 (Swagger)

서버를 켜고(`./gradlew bootRun`) 브라우저에서 엽니다.

- 화면: http://localhost:8080/swagger-ui.html (`/swagger-ui/index.html`로 이동)
- OpenAPI JSON: http://localhost:8080/v3/api-docs

**토큰이 필요한 API 호출하기** (자물쇠 표시가 있는 API)
1. `POST /api/users`를 실행해 응답의 `token`을 복사합니다.
2. 오른쪽 위 **Authorize**에 토큰만 붙여 넣습니다(`Bearer `는 붙이지 않습니다).
3. 이후 요청에 `Authorization: Bearer <토큰>` 헤더가 함께 갑니다.

API 설명은 컨트롤러의 `@Operation`, `@Parameter`와 DTO의 `@Schema`로 적습니다. 컨트롤러 파라미터에 `@CurrentUser`가 있는 API에는 자물쇠 표시가 자동으로 붙습니다. `@CurrentUser(required = false)`(토큰이 있으면 쓰고 없어도 되는 API, 예: 초대 미리보기)는 "토큰 선택"으로 표시됩니다.

## 회식 만들기·초대·참여 흐름

자세한 요청·응답은 Swagger를 봅니다. 화면 순서에 따른 API 호출 순서만 적습니다.

| 상황 | 호출 순서 |
|---|---|
| 처음 쓰는 방장 | 회식 정보 입력(회사 주소, 장소 후보는 `GET /api/restaurants?addressKey=&query=`로 검색, 달력 공휴일, 모두 토큰 없이) → 이름·집·취향 입력 → `POST /api/users`(토큰 받기) → `POST /api/rooms` → 고른 날짜·장소마다 후보 추가 |
| 내 정보가 있는 방장 | 회식 정보 입력 → "지난번 정보로" 확인(바꿨으면 `PATCH /api/users/me`) → `POST /api/rooms` → 고른 날짜·장소마다 후보 추가 |
| 초대 링크로 들어온 사람 | `GET /api/rooms/invite/{code}`(토큰 없어도 됨) → 처음이면 `POST /api/users`, 내 정보가 있으면 "지난번 정보로" 확인 → `POST /api/rooms/invite/{code}/members` |
| 홈 · 회식방 | `GET /api/rooms?filter=ALL\|HOSTED\|INVITED`, `GET /api/rooms/{roomId}`(참여자만) |
| 회식방 하단 "내 정보" | `PATCH /api/rooms/{roomId}/members/me`(이 회식의 회사·술·참석), 집·못 먹는 음식은 `PATCH /api/users/me` |
| 나가기 · 삭제 | `DELETE /api/rooms/{roomId}/members/me`(나가기, 방장은 403, 내 날짜 투표도 지움), `DELETE /api/rooms/{roomId}`(삭제, 방장만) |
| 방장 설정 | `PATCH /api/rooms/{roomId}`(이름·회사·시간·예산·"안 돼요" 익명), `PATCH /api/rooms/{roomId}/members/{memberId}/required`(필수, 공식만) |
| 날짜 후보 달력 | `GET /api/holidays?from=2026-12-01&to=2027-01-31`(공휴일, 최대 366일, 토큰 없이) |
| 일정 탭 (날짜 투표) | `GET /api/rooms/{roomId}/date-options`(후보 + 현황), `POST`·`DELETE .../date-options/{id}`(후보 추가·삭제), `PUT`·`DELETE .../date-options/{id}/votes/me`(내 응답 저장·취소), `GET .../date-options/{id}/non-voters`(미응답 멤버) |
| 장소 탭 (장소 투표) | `GET /api/rooms/{roomId}/restaurants?query=`(음식점 검색, 회식 회사에서 가까운 순, `canAdd`), `GET /api/rooms/{roomId}/venue-candidates`(후보 + 현황), `POST`·`DELETE .../venue-candidates/{id}`(후보 추가·삭제), `PUT`·`DELETE .../venue-candidates/{id}/votes/me`(투표·취소), `GET .../venue-candidates/travel-times`(후보별 회사에서·내 귀가·귀가 평균·최장·내 막차), `GET /api/rooms/{roomId}/areas`(추천 동네, 최대 5곳), `GET .../areas/{stationId}/restaurants?category=`(동네 음식점, 역에서 가까운 순) |
| 확정 탭 | `PUT /api/rooms/{roomId}/confirmation`(날짜·장소 확정·바꾸기, 방장만), `DELETE /api/rooms/{roomId}/confirmation`(확정 취소, 방장만), `GET /api/rooms/{roomId}/routes?to=PLACE\|HOME`(가는 길: 내 출발 회사 → 확정 장소, 확정 장소 → 내 집) |
| 회식방 실시간 | `GET /api/rooms/{roomId}/events`(SSE, 바뀐 종류만 보냄) |
| 알림 | `GET /api/push/public-key`(VAPID 공개키), `PUT /api/push/subscription`(알림 켜기), `DELETE /api/push/subscription`(알림 끄기) |

- **회사와 술 여부는 회식마다 따로 저장**합니다(`room_members`). 내 정보(`users`)의 회사·음주 여부는 다음 회식에 미리 채우는 기본값이고, 내 정보 회사는 비어 있을 때 처음 만들거나 참여한 회식의 회사로 채운 뒤에는 내 정보 수정에서만 바뀝니다.
- 이름·집·못 먹는 음식은 내 정보 하나를 모든 회식이 같이 씁니다.
- **집·회사 주소는 주소 검색(`GET /api/addresses`) 결과의 `roadAddress`와 `addressKey`를 함께 보냅니다.** 서버가 `addressKey`로 행안부 좌표제공 API를 불러 좌표(UTM-K → PostGIS `ST_Transform`으로 위도·경도)를 저장합니다. 클라이언트가 보낸 좌표는 받지 않습니다. 화면이 미리 채운 주소(미리보기의 `hostOfficeAddressKey`, 내 정보의 `officeAddressKey`)를 그대로 보내면 저장된 좌표를 다시 쓰고 행안부를 부르지 않습니다.
  - 오류: 둘 중 하나만 보냄 400 `ADDRESS_400_1`, 좌표가 없는 주소 400 `ADDRESS_400_2`, 좌표 조회 장애 503 `ADDRESS_503_2`(저장하지 않음), 집 근처역과 집 주소를 같이 보냄 400 `USER_400_1`.
  - 집은 근처역과 주소 중 하나만 저장합니다. 집이 주소면 내 정보 조회 때 가장 가까운 역(10km 안)을 `homeNearestStation`으로 계산해 줍니다(저장하지 않음).
  - 저장하기 전, 주소를 고른 직후에는 `GET /api/addresses/nearest-station?addressKey=`로 같은 기준의 가까운 역을 미리 볼 수 있습니다(토큰 없음, 고른 주소 하나에만 부름). 식별값이 없거나 틀리면 400 `ADDRESS_400_3`.
- 다른 참여자의 집과 회사는 어떤 응답에도 나오지 않습니다. 회식 상세의 `me`에만 본인 집이 있습니다.
- **장소 후보별 이동 시간**(`GET /api/rooms/{roomId}/venue-candidates/travel-times`)은 회사에서 = 내 출발 회사(이 회식에서 고른 회사, 좌표가 없으면 회식 회사) → 후보, 귀가 = 후보 → 집입니다. 귀가 평균·최장은 지금 참석 중이고 계산할 수 있는 멤버로만 내며(`commuteMemberCount`명 기준), 다른 멤버의 개별 시간은 주지 않습니다. 후보 목록과는 `candidateId`로 합칩니다. 분은 반올림합니다.
  - **확정 전 회식은 카카오 대중교통의 가장 빠른 경로**(`source: KAKAO`, 걷기·버스 포함, 기다리는 시간 제외)입니다. 우리 추정(아래)은 카카오 대비 ±7분 안이 67%에 그쳐(#68, 버스·GTX-A·급행을 다루지 못함) 사람들이 보는 숫자로는 쓰지 않습니다. 위치는 회사·집 좌표(근처역이면 역 좌표), 장소는 가게 좌표(직접 입력은 역 좌표)이고, 대중교통 경로가 없고 2km 안이면 걷는 시간(직선거리 × 1.3 ÷ 분속 67m)입니다. 부르는 시점 기준 경로라 밤 귀가 시간과 다를 수 있습니다.
  - 호출 수는 후보 × (내 출발 회사 1 + 참석자 수)이고 같은 출발·도착은 한 번만 부릅니다. 필요한 경로를 동시에 8건까지 부르고, 하루 안에 받은 결과는 가는 길과 같은 캐시(`transit-route`)에서 다시 씁니다. 카카오를 기다리는 동안 DB 연결을 잡지 않도록 DB는 먼저 다 읽습니다.
  - **우리 추정**(`source: ESTIMATE`)은 역 사이 지하철 시간만 계산한 값입니다(도보·배차 간격·버스 제외). 회사·집의 가까운 역(10km 안) → 후보 역으로 계산합니다. 이럴 때 추정으로 보여줍니다: **확정된 회식**(완료 포함, 더 고를 일이 없어 카카오 한도를 쓰지 않음), 오늘 이동 시간 몫의 한도가 모자랄 때, 카카오 장애·10초 넘게 늦을 때. 한 화면의 경로를 하나라도 못 받으면 **모든 후보를 추정**으로 보여줍니다(걷기를 포함한 카카오 시간과 지하철만인 추정이 섞이면 후보끼리 비교가 틀어지기 때문). 이미 받은 경로는 캐시에 남아 다음에 다시 씁니다.
  - **하루 한도 나눠 쓰기**: 무료 1,000건 중 이동 시간 800건, 가는 길 200건(`kakao-map.daily-limit`, 택시비 `taxi-fare`는 카카오모빌리티 한도라 따로 3,000건). 서버가 직접 세고 한국 날짜가 바뀌면 0부터 셉니다. 이동 시간은 한 화면에 필요한 건수를 한꺼번에 확보하고, 모자라면 부르지 않습니다. 서버 메모리에서만 세므로 재시작하면 그날은 적게 셀 수 있습니다(넘치면 카카오가 막고, 그때도 추정·503으로 동작합니다).
  - **내 막차**(`myLastTrain`, "23:42")는 장소 역에서 그 시각까지 타면 그날 안에 내 집 역에 갈 수 있는 출발 시각입니다. 실제 열차 시각표(`train_connections`)로 계산해 갈아탈 열차가 이미 끊긴 경우까지 반영합니다(Connection Scan: 연결을 늦은 출발부터 훑어 집에 닿는 연결을 거꾸로 표시, 한 번에 모든 후보의 막차가 나옴). 확정 날짜가 토·일·공휴일(`holidays`)이면 휴일 시각표, 평일이거나 확정 전이면 평일 시각표입니다. 같은 역(같은 노선)에서는 바로 갈아타고, 같은 역 묶음의 다른 노선은 4분입니다. 장소와 집이 같은 역이거나, 그날 안에 갈 수 없거나, 시각표가 없는 역(2호선 지선)이면 null입니다. 여유·임박·끊김은 화면이 회식 끝나는 시각과 비교해 정합니다.
  - 택시비는 이 응답에 없습니다. 후보끼리 비교할 때는 필요 없어 확정 탭 가는 길(`to=HOME`)의 `taxi`로만 줍니다.
  - 지하철 그래프(`subway_edges`)와 열차 연결(`train_connections`)은 서버가 뜰 때 메모리에 올립니다. **구간을 다시 적재하면 서버를 다시 켜야** 반영됩니다. 출발 역 하나에서 다익스트라를 한 번 돌리면 모든 후보까지의 시간이 나오므로, 계산은 후보 수와 상관없이 회사 1번 + 참석자 수만큼입니다. 귀가(여러 장소 → 한 집)는 간선을 뒤집은 그래프에서 집을 출발점으로 계산합니다(6호선 응암 순환처럼 한 방향 구간이 있어서).
- **추천 동네**(`GET /api/rooms/{roomId}/areas`, "여기서 모이면 공평해요")는 지하철역 묶음(호선만 다른 같은 역은 하나) 중 참석자 **귀가 평균이 짧은 순**(같으면 최장이 짧은 순)으로 최대 5곳입니다. 시간은 장소 후보 이동 시간의 우리 추정과 같은 기준(같은 그래프·같은 집 역)입니다. 동네끼리 비교하는 추정치라 가게를 후보로 올린 뒤의 카카오 시간과는 다릅니다(#68 검증에서 순서는 카카오와 97% 일치). 동네마다 참석자 수만큼 카카오를 부르면 하루 한도를 넘어 카카오로 바꾸지 않습니다.
  - 고르는 역: 회식 회사에서 30분 안(회사 좌표가 없는 예전 회식은 조건 없음), 역에서 1km 안 영업 중인 가게 100곳 이상, 귀가에 들어간 참석자 모두가 지하철로 갈 수 있는 역. 음식점 데이터가 서울만 있어 경기·인천 역은 나오지 않습니다(2026-12-09 기준 서울 역 306개 중 300개가 후보).
  - 고르는 조건과 순서는 회식 회사 기준이라 모든 멤버가 같은 목록을 봅니다. 카드의 "회사에서 N분"(`fromOfficeMinutes`)만 내 출발 회사 기준입니다(장소 후보 이동 시간과 같음).
  - 역별 가게 수는 서버가 뜰 때 한 번 셉니다(실측 0.5~0.6초, `AreaStations`). **음식점을 다시 적재하면 서버를 다시 켜야** 반영됩니다.
  - "이 동네 가게 보기"(`GET /api/rooms/{roomId}/areas/{stationId}/restaurants`)는 역 묶음의 어느 역에서든 1km 안인 영업 중인 가게를 역에서 가까운 순으로 20건씩 줍니다. `category`로 종류를 거르고 `query`로 가게 이름을 검색합니다(이름 부분 일치, 음식점 검색과 같은 파라미터). 응답 모양은 음식점 검색과 같습니다(`distanceMeters`만 역에서의 거리).
  - 음식점 검색과 동네 음식점 응답의 `canAdd`는 지금 내가 장소 후보를 올릴 수 있는지입니다(장소 후보 목록의 `canAdd`와 같은 규칙: 공식 회식은 방장만, 번개는 누구나, 확정된 동안은 아무도). 화면은 false면 올리기 버튼을 숨기고, 후보 빼기는 장소 탭에서 합니다.
- 초대 링크에는 회식 ID 대신 초대 코드(`code`)를 쓰고, 참여한 뒤의 회식 API는 회식 ID를 씁니다.
- 참석(`attending`)은 기본 참석이고, 갑작스러운 사정으로 회식에 못 갈 때 불참으로 바꿉니다. 날짜 투표의 돼요/애매해요/안 돼요와는 다른 값입니다.
- **회식방 실시간 반영**(`GET /api/rooms/{roomId}/events`, SSE)은 회식방이 바뀌면 **바뀐 종류만** 보냅니다(`event: VENUE_CANDIDATES_CHANGED`, `data: {"type":"VENUE_CANDIDATES_CHANGED"}`). 화면은 종류를 받으면 해당 API를 다시 부릅니다. 응답이 사람마다 달라서(내 귀가·막차, 삭제 권한, 익명 투표) 이벤트에 데이터를 담지 않습니다. 종류와 다시 부를 API는 Swagger 설명에 있습니다.
  - 인증은 다른 API와 같은 `Authorization` 헤더입니다. 브라우저 기본 EventSource는 헤더를 못 보내므로 fetch 기반 SSE로 연결합니다(기기 토큰은 만료가 없어 주소에 넣지 않습니다).
  - 이벤트는 트랜잭션이 커밋된 뒤에 보냅니다(`@TransactionalEventListener(AFTER_COMMIT)`). 실패한 요청은 보내지 않고, 바꾼 사람 본인(다른 탭)에게도 보냅니다. 내 정보를 바꾸면(이름·못 먹는 음식·집) 내가 참여 중인 회식방 모두에 `MEMBERS_CHANGED`를 보냅니다.
  - 연결되면 `CONNECTED`, 그 뒤 25초마다 `:heartbeat` 주석 줄이 옵니다. 30분 뒤 서버가 닫으며, 다시 연결하면 화면 데이터를 전부 다시 불러옵니다(놓친 이벤트를 다시 보내지 않음). 나가면 그 사람의 연결을, 삭제하면 `ROOM_DELETED`를 보낸 뒤 방의 연결을 모두 닫습니다.
  - 연결 목록은 서버 메모리(`RoomEventHub`)에 둡니다(서버 1대 기준). 여러 대가 되면 Redis Pub/Sub으로 서버끼리 이벤트를 나눠야 합니다.
  - SSE 연결이 끝날 때의 비동기 재디스패치(`DispatcherType.ASYNC`)는 `SecurityConfig`에서 열어 둡니다. 토큰 필터가 재디스패치에서 다시 돌지 않아, 막아 두면 응답을 보낸 뒤 Access Denied ERROR가 남습니다.
- **웹 푸시 알림**(`/api/push`)은 회식방을 보고 있지 않아도 브라우저 알림으로 알립니다. 확정·확정 바꾸기·확정 취소는 참여 중인 멤버(확정·취소한 방장 제외, 불참 포함)에게, 시작 3시간 전 리마인드는 참석 멤버에게 갑니다.
  - 구독은 **사용자마다 하나**입니다(지금은 사용자 1명 = 기기 토큰 1개). 같은 브라우저 주소가 다른 사용자에게 있으면 그 구독을 지웁니다(토큰을 잃어 새 사용자가 된 브라우저에 이전 사람의 알림이 가지 않게). 회식방별로 끄는 기능은 없습니다.
  - 서버가 구독 주소로 요청을 보내므로(SSRF 방지) https이고 Chrome(FCM)·Firefox·Safari·Edge 푸시 서버인 주소만 받습니다.
  - 알림은 커밋된 뒤에만 가고, 받을 사람·구독은 바로 읽은 뒤 푸시 서버 호출만 전용 스레드(2개)에서 합니다. 그래서 확정 응답이 푸시 서버를 기다리지 않습니다. 푸시 서버가 404·410을 주면 구독을 지웁니다.
  - 리마인드는 1분마다 "시작 3시간 전이 지났고 아직 보내지 않은" 확정 회식을 찾아 보내고 `rooms.reminded_at`에 남깁니다(두 번 보내지 않음). 확정을 바꾸거나 취소하면 지워서 새 일정으로 다시 보냅니다. 시작 3시간 안쪽에 확정했거나 이미 시작했으면 보내지 않습니다.
  - 본문 암호화(RFC 8291 `aes128gcm`)와 VAPID 서명(RFC 8292, ES256)은 JDK 암호화 API로 직접 구현했습니다(`push/crypto`). 자바 웹 푸시 라이브러리는 관리가 멈췄고 오래된 BouncyCastle에 의존해서입니다.
- 권한: 참여자가 아니면(나감·삭제 포함) 404 `ROOM_404`, 방장 전용 API를 일반 참여자가 부르면 403 `ROOM_403_2`, 방장의 나가기는 403 `ROOM_403_1`입니다.
- 방장이 회식 설정에서 회사를 바꿔도 이미 참여한 멤버의 회사는 그대로입니다(초대 미리보기의 방장 회사만 바뀜).
- 날짜 후보 추가·삭제는 공식 회식은 방장만, 번개는 참여자 전원이 합니다. 지난 날짜는 추가할 수 없습니다.
- 날짜 투표 현황은 돼요 많은 순 → 애매해요 적은 순 → 날짜 빠른 순이고, 지금 참석 중인 멤버의 응답만 셉니다. 불참 중에는 투표할 수 없고, 불참 전에 한 응답은 보관했다가 다시 참석하면 다시 셉니다.
- "안 돼요" 익명(공식 회식)이 켜지면 애매해요·안 돼요를 누른 사람 이름을 서버 응답에서 뺍니다(인원은 보여 주고, 필수 멤버의 안 돼요는 이름도 보여 줌).
- 장소 후보는 검색한 가게(`restaurantId`)나 직접 입력(가게 이름·가까운 역·종류) 중 하나로 올리고, 1인 예상 금액·지도 링크는 선택입니다. 같은 가게는 한 회식에 한 번만 올릴 수 있습니다(직접 입력은 막지 않음).
- 장소 후보 추가는 날짜와 같이 공식 = 방장만, 번개 = 전원입니다. 삭제는 방장은 전부, 번개에서는 내가 올린 후보만입니다.
- 장소 투표는 좋아요 방식이라 여러 후보에 투표할 수 있고, 표 많은 순 → 먼저 올린 순으로 보여 줍니다. 불참·나가기 규칙은 날짜 투표와 같습니다(불참 중 투표 불가·집계 제외, 나가면 투표 삭제).
- 확정·확정 취소는 공식·번개 모두 방장만 하고, 날짜 후보 하나와 장소 후보 하나를 함께 확정합니다. 지난 날짜(한국 날짜 기준)는 확정할 수 없고(400 `ROOM_400_2`), 확정된 회식을 다시 확정하면 새 날짜·장소로 바뀝니다.
- 확정된 동안은 날짜·장소 후보 추가·삭제와 투표가 잠깁니다(409 `VOTE_409_6`, 목록의 `roomConfirmed: true`). 방장이 확정을 취소하면 다시 열리고 그동안의 투표는 남아 있습니다.
- **가는 길**(`GET /api/rooms/{roomId}/routes?to=PLACE|HOME`, 확정 탭)은 카카오맵 대중교통 경로 조회 결과입니다. `PLACE`는 내 출발 회사(좌표가 없으면 회식 회사) → 확정 장소, `HOME`은 확정 장소 → 내 집(근처역이면 역 좌표)이고, 장소 좌표는 검색한 가게면 가게, 직접 입력이면 고른 역입니다.
  - 백엔드가 카카오를 대신 부릅니다. 집 좌표를 브라우저로 내보내지 않고, REST 키를 프론트에 두지 않기 위해서입니다.
  - 카카오가 준 경로(지하철·버스·버스+지하철)를 **모두** 주고 **총 시간이 짧은 순**(같으면 환승이 적은 순)으로 정렬합니다. 카카오 순서는 시간순이 아닙니다.
  - 출발 시각을 지정할 수 없어 **부르는 시점 기준** 경로입니다. 출발·도착 시각은 화면이 회식 시간으로 계산하고, 막차는 장소 후보 이동 시간의 `myLastTrain`을 씁니다.
  - 카카오는 출발지 → 첫 정거장, 마지막 정거장 → 도착지 걷는 구간을 따로 주지 않고 총 시간에만 넣습니다. 그 차이를 두 직선거리의 비율로 나눠 앞뒤 걷기 구간을 만들고, 분은 누적 시간으로 반올림해 구간 합 = 총 시간이 되게 합니다. 기다리는 시간은 들어 있지 않습니다.
  - 노선 색과 종착역 방향은 응답에 없습니다. 화면은 `lineName`·`lineType`으로 색을 정합니다.
  - 같은 출발·도착 좌표(소수 다섯째 자리)의 결과는 1시간 안에 받은 것이면 다시 씁니다(출발할 때·집에 갈 때 보는 화면). 캐시(`transit-route`)는 장소 탭 이동 시간과 함께 쓰므로, 확정 전에 장소 탭에서 받은 경로도 1시간 안이면 그대로 씁니다. 캐시는 카카오 운영정책(사용자 편의 목적, 최신 상태 유지)에 맞춰 하루를 넘기지 않습니다. 같은 회사 → 같은 장소인 멤버들은 카카오를 한 번만 부릅니다. 새로 부를 때는 가는 길 몫의 하루 한도(200건)에서 셉니다. 카카오 장애는 캐시하지 않고, 경로 없음(빈 목록)은 캐시합니다. 카카오를 기다리는 동안 DB 연결을 잡지 않도록 위치를 읽는 트랜잭션은 카카오 호출 전에 끝냅니다.
  - **택시비**(`taxi`, `HOME`만): 확정 장소 → 내 집을 **회식이 끝나는 시각**(확정 날짜 + 시작 + 소요 시간, 자정을 넘기면 다음 날)에 탄다고 보고 계산합니다. 카카오모빌리티 미래 운행 정보 길찾기(`apis-navi.kakaomobility.com/v1/future/directions`)의 택시 요금(실제 도로·그 시각의 막힘 반영)에 우리 심야 할증(22~23시·02~04시 20%, 23~02시 40%)을 곱하고 100원 단위로 맞춥니다(`source: KAKAO`). 카카오 요금에는 심야 할증이 없습니다(강남역 → 마포구청을 14시·23시로 불러 23시가 더 싸게 나옴). 출발 시각을 정할 수 있어 이 API를 골랐습니다: 출발 시각이 "지금"인 자동차 길찾기는 화면을 연 시각의 막힘으로 요금을 냅니다.
    - 같은 장소·집·출발 시각은 하루 동안 다시 씁니다(`taxi-fare` 캐시). 하루 한도는 3,000건입니다(무료 5,000건. 넘으면 막는지 과금하는지 문서에 없어 낮게 둠).
    - 카카오로 받지 못하면 직선거리 × 1.3, 기본 4,800원(1.6km) + 131m당 100원 + 심야 할증으로 어림합니다(`source: ESTIMATE`): 끝나는 시각이 이미 지났는데 끝나기 전에 받아 둔 요금이 없음(카카오는 지난 시각을 받지 않음. 막차를 놓쳐 택시비를 보는 때가 끝난 뒤라, 받아 둔 요금이 있으면 그것을 씀), 시작 시간 없음(할증 없이), 오늘 한도 초과, 카카오 장애. 택시비를 받지 못해도 경로는 그대로 줍니다. 경기·인천 요금은 넣지 않습니다.
  - 오류: 확정 전 409 `ROUTE_409`, 회식 날짜가 지남 409 `ROUTE_409_2`(카카오를 부르지 않음), `HOME`인데 집 정보 없음 400 `ROUTE_400_1`, 회사·장소 위치를 모름 400 `ROUTE_400_2`, 카카오 장애·키 없음·오늘 한도 초과 503 `ROUTE_503`.
- 진행 상태(`progress`: 진행 중·확정·완료)는 저장하지 않고 확정 날짜와 오늘 날짜로 계산합니다.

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

지하철역 정제 스크립트 테스트도 같은 방식입니다 (`scripts/restaurants` 대신 `scripts/stations`).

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

## 지하철역 데이터 적재

집 근처역 선택, 역 검색, 주소의 "OO역 도보 N분", 이동 시간 계산에 쓰는 수도권(서울·경기·인천) 지하철역을 `subway_stations` 테이블에 넣습니다.
원본과 정제 CSV는 `data/` 아래에 두고 커밋하지 않습니다.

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

- 수도권 밖 도시철도와 자기부상철도를 빼고, 역사 주소가 서울·경기·인천인 역만 남깁니다 (1호선 충남 구간, 경춘선 강원 구간 제외).
- 노선명을 부르는 이름으로 바꿉니다 (경부선·경인선 → 1호선, 분당선·수인선 → 수인분당선 등). 원본은 법정 노선(선로) 기준이라, 경원선은 용산~왕십리를 경의중앙선, 청량리부터를 1호선으로 나눕니다(`LINE_BY_STATION`).
- **표에 없는 노선명이 나오면 멈춥니다.** 새 노선이 생겼다는 뜻이니 스크립트의 `LINE_NAMES` 또는 `EXCLUDED_LINES`에 추가하세요.
- 역 이름은 괄호 부제와 끝의 "역"을 뗀 기본 이름입니다 (`청량리(서울시립대입구)`, `청량리역` → `청량리`). 같은 역·같은 노선 중복 행은 하나로 합칩니다.
- 같은 노선에서 역번호가 같은데 이름이 다른 행은 한 역으로 합치고 괄호 없는 이름을 남깁니다 (7호선 `이수`와 `총신대입구(이수)` → `이수`).
- 좌표가 주소의 시·도와 맞지 않는 행은 빼고 실행 결과에 `[좌표 오류로 제외]`로 출력합니다 (현재 양원역).
- 원본 오류는 수정 표 `FIXES`로 고칩니다.
  - 빠진 노선 보충: 2호선 까치산 (5호선 까치산 좌표 사용)
  - 다른 역 좌표가 들어간 역: 4호선 이촌 (원본 좌표가 신용산과 같음 → 경의중앙선 이촌 좌표 사용)
  - 고칠 수 없는 역 제외: 5호선 마곡 (원본 좌표가 발산과 같고, 빌려올 다른 노선이 없음)
- 같은 노선에서 이름이 다른 두 역이 100m 안에 있으면 멈춥니다. 한쪽에 다른 역 좌표가 들어간 경우라서, 확인한 뒤 `FIXES`에 추가하세요.

출력 CSV 컬럼: `name, line, region, longitude, latitude, source_code`
(`region`은 `StationRegion` enum 이름, `source_code`는 원본 역번호이며 운영기관마다 번호가 겹쳐 참고용입니다)

### 3. 적재

```bash
./gradlew bootRun --args='--spring.profiles.active=load-stations'
```

- CSV 경로 기본값은 `data/stations/stations_normalized.csv`이고, `--station.load.csv-path=<경로>`로 바꿀 수 있습니다.
- (역 이름, 호선)이 같으면 같은 역입니다. 새 역은 추가하고, 이미 있는 역은 **지역·좌표·역 코드가 바뀐 경우에만** 갱신하므로 역 ID가 유지됩니다.
- CSV에 없는 역은 **지우지 않고** 로그에 경고만 남깁니다. 사용자 집 근처역, 구간, 막차가 역을 참조하기 때문입니다. 역 이름이 바뀐 경우(예: 당고개 → 불암산)는 참조를 옮긴 뒤 직접 정리하세요.
- CSV 형식이 틀리거나(헤더, 지역 값) 같은 역·호선이 두 번 나오면 아무것도 쓰지 않고 멈춥니다. 전체가 한 트랜잭션이고, 다른 적재가 실행 중이면 실패합니다(advisory lock).

### 4. 적재 결과 확인

같은 CSV로 다시 적재하면 로그에 `추가 0개, 갱신 0개`가 나와야 합니다.

```sql
SELECT line, count(*) FROM subway_stations GROUP BY line ORDER BY line;

-- 이름이 같은 다른 역은 지역으로 구분된다
SELECT name, line, region FROM subway_stations WHERE name = '양평';
```

## 지하철 구간 적재

역 사이 이동 시간과 환승을 `subway_edges`에, 막차 계산용 평일·휴일 열차 연결을 `train_connections`에 넣습니다.
**지하철역을 먼저 적재해야 합니다** (위 "지하철역 데이터 적재").

```bash
./gradlew bootRun --args='--spring.profiles.active=load-subway-edges'
```

### 받기: KRIC → `data/kric/{weekday|holiday}/{노선 코드}.json`

- 노선마다 도시철도 전체노선정보(역 목록)와 역별 **평일·휴일** 열차 시각표를 받아 파일로 저장합니다. 파일이 이미 있는 노선은 다시 받지 않습니다. 다시 받으려면 `--subway.load.refresh=true`를 붙이세요.
- 처음에는 요일마다 약 800번 호출해 10분쯤 걸립니다. 빠르게 연달아 부르면 KRIC이 JSON 대신 GIF 오류 페이지를 보내므로, 호출 사이에 간격(`kric.api.request-interval`)을 두고 실패하면 다시 시도합니다(`kric.api.max-attempts`).
- 중간에 실패해도 다 받은 노선의 파일은 남아, 다시 실행하면 이어서 받습니다. `data/`는 커밋하지 않습니다.
- 받는 노선: `KricStationMatcher.LINES` (수도권 23개 노선). 자기부상(`M1`)은 역 데이터에서 뺐고, GTX-A(`A`)는 역 데이터가 아직 없습니다.
- 토요일 시각표는 일부 노선에만 있어 받지 않고, 토요일도 휴일 시각표를 씁니다. 2호선은 휴일 시각표가 없어(2026-12 확인) 휴일에도 평일 시각표를 씁니다.
- **2호선 지선(성수~신설동, 신도림~까치산) 8개 역은 KRIC 시각표가 없습니다**(역 코드를 바꿔도 평일·휴일 모두 0건). 이 구간은 좌표 거리로 추정합니다(아래 넣기 2-1).

### 넣기

1. **KRIC 역 → 우리 역 연결** (`KricStationMatcher`): 노선 코드를 호선 이름으로 바꾸고(`K1` → 수인분당선), 역 이름은 역 정제와 같이 괄호 부제와 끝의 "역"을 뗍니다. 이름이 바뀐 역(신길온천 → 능길 등)은 별칭 표로 맞춥니다. 수도권 밖(1호선 충남, 경춘선 강원)과 역 데이터에서 뺀 역(마곡, 양원 등)은 넘어가고, **그 밖의 역이 연결되지 않으면 DB를 건드리지 않고 멈춥니다.** 새 역이나 이름이 바뀐 역이니, 역 데이터를 다시 적재하거나 별칭·제외 표를 고치세요.
2. **열차 이동 구간** (`RideEdgeBuilder`): 시각표에는 방향·행선지가 없어, 같은 열차 번호의 정차를 시각순으로 이어 연속한 두 역을 구간으로 만듭니다. 시간은 그 구간을 지난 열차들의 **중앙값**(출발 시각 기준, 정차 시간 포함)입니다. 노선 순서가 아니라 열차 순서로 만들어 지선·순환선도 맞게 이어집니다. 다른 열차가 사이 역에 선 구간(**급행**이 건너뛴 구간)은 뺍니다. KRIC 시각표에는 열차 한두 편의 시각이 다른 역과 뒤바뀐 오류가 있어(5호선 5056 열차), 구간도 건너뛴 구간도 **열차 3편 이상**에서 나와야 인정합니다. 열차가 적은 구간은 로그에 경고로 남기고 빼되, 그 구간이 아니면 이어지지 않는 역을 잇는 구간(하루 2편인 경의중앙선 문산→운천 등)은 살립니다. 자정을 넘는 열차는 이어서 재고, 우리 역과 연결되지 않은 정차는 빼고 이어서 노선 중간의 빠진 역(마곡)은 앞뒤 역이 바로 이어집니다.
   - 2-1. **시각표가 없는 구간 추정** (`EstimatedRideEdges`): 2호선 지선은 두 역의 직선거리 ÷ 2호선 시각표 구간들의 평균 속도(직선거리 합 ÷ 시간 합)로 시간을 정합니다. KRIC 노선정보의 역 순서는 본선과 지선이 섞여 있어, 지선의 역 순서는 코드의 표(`NO_TIMETABLE`)에 적었습니다. 시각표 구간이 있으면 추정하지 않고, 표의 역이 역 데이터에 없으면 멈춥니다. 로그에 추정한 구간이 따로 나옵니다.
3. **환승**: 이름·지역이 같은 역(호선만 다른 같은 역, 역 검색 묶음과 같은 기준)끼리 양방향으로 만듭니다. KRIC 환승정보에는 거리·시간이 비어 있어 모든 환승에 같은 시간(`subway.load.transfer-minutes`, 기본 4분)을 씁니다.
4. **열차 연결** (`TrainConnectionBuilder`, 막차용): 같은 열차 번호의 정차를 시각순으로 이어 "앞 역 출발 → 다음 역 도착"을 한 줄로 만듭니다(평일 약 23만 5천, 휴일 약 20만). 30분 넘게 벌어지면 다른 운행으로 끊고, 운행마다 번호(`trip`)를 매깁니다. 시각은 운행일 0시부터 초이고 03시 전은 24시간을 더합니다. 막차는 실제 열차로 계산하므로 **급행이 건너뛴 연결도 남깁니다.** 다만 시각이 뒤바뀐 열차가 만든 연결을 빼려고, 같은 두 역을 잇는 운행이 3개 이상이거나 2번에서 인정한 구간이어야 남깁니다(빠진 연결은 로그에 경고. 하루 1~2편인 급행 연결도 빠지는데, 막차가 실제보다 이르게 나오는 쪽으로만 틀립니다).
5. 한 트랜잭션에서 **기존 구간·연결을 모두 지우고 새로 넣습니다.** 같은 파일로 다시 적재하면 같은 결과입니다. 다른 적재가 실행 중이면 실패합니다(advisory lock).

### 적재 결과 확인

로그에 노선마다 `구간 N개, 이어진 역 M/K개`, 요일마다 `열차 연결 N개 (운행 M개)`가 나옵니다. 10분이 넘는 구간은 경고로 남깁니다. **적재한 뒤에는 서버를 다시 켜야** 이동 시간·막차에 반영됩니다.

```sql
-- 역삼 → 강남 (2호선)
SELECT f.name, t.name, e.minutes
  FROM subway_edges e
  JOIN subway_stations f ON f.id = e.from_station_id
  JOIN subway_stations t ON t.id = e.to_station_id
 WHERE e.kind = 'RIDE' AND f.name = '역삼' AND f.line = '2호선';
```

## 부하 테스트 (이동 시간 API 기준값)

장소 후보별 이동 시간 API의 **동기 계산 기준값**입니다. 나중에 Redis 캐시·Kafka 미리 계산을 붙인 뒤 같은 스크립트로 비교합니다.

> 기준값(873 req/s·p95 38ms)은 우리 추정만 계산하던 때(#38) 값입니다. 지금은 확정 전 회식이 카카오를 부르므로, 같은 조건으로 재려면 2번 실행 인자에 `--kakao-map.daily-limit.travel-time=0`을 더하세요(카카오를 부르지 않고 추정으로 나옵니다). 그대로 돌리면 처음 한 번 후보 10 × 11건 정도를 부르고(하루 한도에서 셈), 그 뒤로는 캐시를 씁니다.

1. 로컬 DB에 역·지하철 구간을 적재합니다 (위 "지하철역 데이터 적재", "지하철 구간 적재").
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

### 기준값 (2026-12-08, 동기 계산)

로컬 Windows PC 한 대에서 서버·PostgreSQL(Docker)·k6(Docker)를 함께 실행했습니다. 참여자 10명 × 후보 10개, 동시 사용자 20명, 30초.

| 항목 | 값 |
|---|---|
| 처리량 | 873 req/s (30초 동안 26,763건, 실패 0건) |
| 응답 시간 평균 / 중앙값 | 22.1ms / 19.9ms |
| p90 / p95 / p99 | 29.1ms / 38.2ms / 62.0ms |
| 최대 | 131.5ms |

요청 한 번에 다익스트라 11번(회사 1 + 참석자 10)과 DB 조회(멤버, 후보, 회사의 가까운 역)를 합니다.

#40에서 내 막차(Connection Scan 1번, 평일 연결 23만 5천 개 중 모든 후보의 막차가 나올 때까지)와 택시비를 더한 뒤 같은 조건으로 다시 쟀습니다: 838 req/s, 평균 22.6ms, p95 31.6ms, p99 43.1ms (최대 454.8ms는 첫 요청 무렵의 JIT 준비). 기준값과 차이는 측정 오차 수준입니다.
