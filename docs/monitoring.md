## 모니터링

서버 지표를 Prometheus가 5초마다 수집하고 Grafana가 그래프로 보여줍니다. 그래프 설명은 대시보드의 각 그래프 제목 옆 ⓘ에 있습니다.

### 실행

```bash
docker compose --profile monitoring up -d     # DB, Redis, Kafka, Prometheus, Grafana 실행
docker compose stop prometheus grafana        # Prometheus, Grafana 종료
```

- 대시보드: http://localhost:3001/d/hoesikday-backend
- 그래프가 비어 있으면 http://localhost:9090/targets 에서 서버 연결 상태를 확인합니다.
- "보내지 못한 알림 (DLT)"이 0보다 크면 보관된 알림과 실패 이유를 확인합니다.
  ```bash
  docker exec hoesikday-kafka sh -c '/opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic room-notifications-dlt --from-beginning --timeout-ms 5000 --formatter-property print.headers=true'
  ```
- 행안부는 오류도 HTTP 200으로 응답해 외부 API 그래프에 `SUCCESS`로 나옵니다. "서버 오류 (5xx)"에서 확인합니다.

### 지표나 그래프를 추가할 때

- **태그에 사용자 ID, 회식 ID, 주소, 좌표, 토큰을 넣지 않습니다.**
- 그래프는 `docker/grafana/dashboards/backend.json`에서 고칩니다. Grafana 화면에서 고친 내용은 저장되지 않습니다.

### 배포할 때

- **관리용 포트(8081)를 외부에 열지 않습니다.** 토큰 없이 서버 내부 정보를 볼 수 있습니다.
- Grafana를 외부에 공개하려면 로그인 없는 접속(`GF_AUTH_ANONYMOUS_ENABLED`)을 끄고 관리자 비밀번호를 설정합니다.
- `docker/prometheus/prometheus.yml`의 수집 주소를 배포 환경에 맞게 바꿉니다.
