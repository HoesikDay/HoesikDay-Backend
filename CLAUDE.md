## HoesikDay Backend

회식 날짜, 장소를 투표로 정하고 확정 후 가는 길, 막차, 택시비까지 알려주는 서비스 회식날의 백엔드 API 서버.
Java 25, Spring Boot 4.2, Spring Data JPA, PostgreSQL 17 + PostGIS, Redis, Kafka. 프론트는 별도 저장소(Next.js) 운영.

### Commands

```bash
docker compose up -d                                  # 로컬 DB, Redis, Kafka (.env 필요, README "시작하기")
./gradlew bootRun                                     # 서버 실행 (프로젝트 루트에서). Swagger: localhost:8080/swagger-ui.html
./gradlew test --tests "*DateOptionControllerTest"    # 특정 테스트만
./gradlew build                                       # 컴파일 + 전체 테스트 (PR 전 필수)
```
- 테스트는 Testcontainers를 쓰므로 Docker가 켜져 있어야 한다. 로컬 DB, Redis, Kafka와 외부 API 키는 필요 없다.
- 작업 중에는 관련 테스트만 돌리고 마무리할 때 `./gradlew build`로 전체를 확인한다.

### Architecture

- 도메인별 패키지(`room`, `vote`, `route` 등) 안에 `controller / service / repository / entity / dto / exception`을 둔다. 공통 코드는 `global`에 둔다.
- Controller → Service → Repository. Controller는 Repository를 직접 부르지 않고 `ApiResponse.ok(...)`로 감싸기만 한다.
- 회식 API의 참여자, 방장 확인은 `RoomAccess`, 후보·투표 가능 여부는 `VoteRules`를 사용한다.
- 인증은 기기 토큰 방식이고 사용자 ID는 `@CurrentUser Long userId`로 받는다. 토큰 없이 여는 API만 `SecurityConfig`에 추가한다.
- 회식방 데이터가 바뀌면 RoomChangedEvent를 발행한다. SSE 전송은 DB 트랜잭션이 커밋된 뒤에 하며 서비스에서 직접 보내지 않는다.
- 푸시 알림은 `NotificationOutbox`에 같은 트랜잭션으로 저장하고 Kafka를 거쳐 보낸다. Kafka 메시지와 로그에 구독 주소와 키를 넣지 않는다.
- 외부 API 클라이언트는 도메인의 `client` 패키지에 두고 `RestClients`로 만든다.
- 캐시는 `SafeCaches`로 만들고 `CacheConfig`에 이름과 값 타입을 등록한다. Redis가 꺼져도 API가 동작해야 하며, 캐시 키에 좌표가 있으므로 로그에 남기지 않는다.

### Conventions

**API/DTO**
- DTO는 `record`로 만들고 이름은 `~Request`, `~Response`로 끝낸다. 
  - 예외: "안 보냄"과 "null로 지움"을 구분하는 PATCH 요청은 `UpdateRoomRequest`처럼 `Optional` 필드를 둔 클래스로 만든다.
- 요청 DTO에는 Bean Validation을 `message`와 함께 적용한다.
- 새 API에는 `@Operation`·`@Parameter`·`@Schema`를 쓰고 오류 코드를 작성한다.

**예외**
- 도메인 규칙 위반은 `{Domain}ErrorCode` + `{Domain}Exception`으로 던진다. 코드 형식은 `VOTE_409_1`(도메인_HTTP 상태_번호)이다.
- 이미 쓰는 오류 코드의 의미를 바꾸거나 없앤 번호를 재사용하지 않는다.

**JPA/DB**
- Service 클래스에 `@Transactional(readOnly = true)`, 쓰기 메서드에 `@Transactional`을 붙인다.
- 연관관계는 `LAZY`로 두고, 목록 조회는 fetch join 등으로 N+1을 막는다.
- 엔티티는 `protected` 기본 생성자 + private 생성자의 `@Builder`로 만들고, 상태는 `delete()`처럼 의도가 드러나는 메서드로 바꾼다.
- `@SQLRestriction`이 붙은 엔티티(`User`, `Room`, `DateOption`, `VenueCandidate`, `Restaurant`)는 삭제(음식점은 폐업)된 행이 조회에서 자동으로 빠진다. 네이티브 쿼리에는 이 조건이 자동으로 붙지 않으므로 직접 넣는다.
- 부분 유니크·GIST·trigram 인덱스처럼 JPA로 표현할 수 없는 스키마는 `schema.sql`에 쓴다. 서버를 켤 때마다 실행되므로 여러 번 실행해도 안전하게 작성한다.
- `ddl-auto: update`는 엔티티에서 뺀 컬럼, 테이블을 지우지 않는다. 지우려면 `schema.sql`에 `DROP ... IF EXISTS`를 추가한다.

**시간**
- 오늘이나 지금으로 판단하는 로직은 `Clock` 빈을 주입받아 `LocalDate.now(clock)`으로 쓴다.

**테스트**
- 메서드 이름은 한국어로 쓴다. 예: `지난_날짜는_추가할_수_없다()`
- API 테스트는 `@SpringBootTest` + `@AutoConfigureMockMvc` + `@Import(TestcontainersConfiguration.class)`로 실제 PostgreSQL에서 확인한다.
- 외부 API는 `support`의 `Fake~Configuration`으로 대신한다. 캐시는 테스트에서 기본으로 꺼져 있다.

### Do NOT

- 엔티티를 API 응답으로 반환하지 않는다.
- `RuntimeException`, `IllegalArgumentException`으로 도메인 오류를 알리지 않는다.
- 운영 코드에 `@Autowired` 필드 주입을 쓰지 않는다. `@RequiredArgsConstructor` + `final`을 쓴다.
- 엔티티에 `@Setter`, `@Data`를 붙이지 않는다.
- 외부 API를 기다리는 동안 DB 트랜잭션을 잡고 있지 않는다. DB를 먼저 읽고 트랜잭션을 끝낸 뒤 호출한다.
- 테스트에서 실제 외부 API를 부르지 않는다.
- 다른 참여자의 집, 회사 위치나 개별 이동 시간, 익명 투표의 경우 이름을 응답에 넣지 않는다.
- `.env`, API 키, 토큰, `data/`의 원본, 정제 데이터를 커밋하지 않는다.
- `docker compose down -v`는 로컬 DB 데이터를 모두 지우므로 확인 없이 실행하지 않는다.

### Git

- 이슈를 먼저 만들고 `develop`에서 `{타입}/#{이슈 번호}` 브랜치를 생성한다. 예: `feat/#72`
- 커밋은 `{타입}: {한국어 설명}` 형식이다. 타입은 `feat`, `fix`, `refactor`, `test`, `docs`, `chore`
- PR 본문은 `.github/pull_request_template.md`를 따른다. API나 도메인 규칙이 바뀌면 `docs/`의 해당 문서도 같은 PR에서 고친다.

### References

필요할 때 해당 문서만 읽는다.

- 권한, 투표, 확정, 실시간, 알림 규칙: `docs/domain-rules.md`
- 음식점, 지하철 데이터 적재: `docs/data-loading.md`
- 부하 테스트: `docs/load-test.md`
- 모니터링 실행, 지표 추가 규칙: `docs/monitoring.md`
- 배포, 되돌리기, 서버 설정: `docs/deployment.md`
  