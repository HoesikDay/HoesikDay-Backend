### PR 요약
-

### 관련 이슈
- #

### 작업 내용
-

### 테스트 방법
<!-- 리뷰어가 직접 확인할 수 있는 방법 (실행한 테스트, 호출해 본 API, 확인한 쿼리 등) -->
-

### 리뷰 포인트
<!-- 특히 봐줬으면 하는 부분, 고민했던 설계, 확신이 없는 부분 -->
-

### 체크리스트
#### 공통
- [ ] `./gradlew build`(컴파일 + 테스트)가 통과한다
- [ ] 변경한 로직에 대한 JUnit 테스트를 추가했다
- [ ] 민감 정보(`.env`, 비밀번호, 토큰, API 키)를 커밋하지 않았다

#### API (해당 시)
- [ ] 엔티티를 직접 반환하지 않고 응답 DTO로 변환해 반환했다
- [ ] 요청 DTO에 Bean Validation(`@NotNull`, `@NotBlank`, `@Size` 등)을 적용했다
- [ ] 도메인 규칙 위반은 `{Domain}ErrorCode` + `BusinessException` 하위 예외로 처리했다 (`RuntimeException`,`IllegalArgumentException` 등을 직접 던지지 않음)

#### JPA (해당 시)
- [ ] 엔티티 상태는 `@Setter` 대신 의도가 드러나는 메서드로 변경했다
- [ ] 연관관계는 `LAZY`로 설정하고, 목록 조회에서 N+1이 생기지 않는지 확인했다 (fetch join, `@EntityGraph` 등)
- [ ] 쓰기 메서드에는 `@Transactional`, 조회 메서드에는 `@Transactional(readOnly = true)`를 적용했다

#### 스키마 변경 (해당 시)
- [ ] ERD 문서에 변경 사항을 반영했다
- [ ] 로컬 DB를 초기화해야 하는지 PR 본문에 적었다

#### 문서 (해당 시)
- [ ] 필요하면 README.md 또는 DECISIONS.md를 업데이트했다

<br>
(이슈에 대한 작업완료시) close #이슈번호
