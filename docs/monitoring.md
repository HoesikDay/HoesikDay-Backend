## 모니터링

서버 지표를 Prometheus가 5초마다 수집하고 Grafana가 그래프로 보여줍니다. 그래프 설명은 대시보드의 각 그래프 제목 옆 ⓘ에 있습니다.

### 로컬에서 실행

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

### 운영 서버

Prometheus와 Grafana를 서버에 두지 않고, 수집기(Grafana Alloy)가 60초마다 앱 지표와 서버의 디스크, 메모리 사용량을 읽어 Grafana Cloud로 보냅니다. 서버가 멈춰도 직전 지표를 볼 수 있고 서버 메모리를 적게 씁니다.

1. Grafana Cloud의 Prometheus 연결 정보에서 전송 주소(remote write URL), 사용자 ID, 토큰을 확인합니다. 토큰에는 지표 쓰기 권한만 줍니다.
2. EC2의 `.env`에 `GRAFANA_CLOUD_METRICS_URL`, `GRAFANA_CLOUD_METRICS_USER`, `GRAFANA_CLOUD_METRICS_TOKEN`을 적습니다.
3. EC2에서 수집기를 켭니다. 앱을 배포해도 수집기는 바뀌지 않으므로 `docker/alloy`나 토큰을 바꾸면 다시 실행합니다.
   ```bash
   docker compose --profile monitoring up -d --force-recreate alloy
   docker compose --profile monitoring logs --tail 50 alloy     # 전송 오류 확인
   ```
4. Grafana Cloud의 Dashboards > New > Import에 `docker/grafana/dashboards/backend.json`을 올리고, 화면 왼쪽 위에서 데이터 소스를 `grafanacloud-<스택 이름>-prom`으로 고릅니다.

### 지표나 그래프를 추가할 때

- **태그에 사용자 ID, 회식 ID, 주소, 좌표, 토큰을 넣지 않습니다.**
- 운영 서버는 `docker/alloy/config.alloy`에 적은 지표만 보냅니다. 새 지표를 쓰면 여기에도 추가합니다. (무료 한도: active series 1만 개)
- 초당 횟수나 p95는 계산 구간을 `[$__rate_interval]`로 적습니다. 수집 주기가 로컬(5초)과 운영(60초)에서 달라 `[1m]`처럼 고정하면 운영에서 그래프가 비어 있을 수 있습니다.
- 그래프는 `docker/grafana/dashboards/backend.json`에서 고칩니다. 로컬은 Grafana 화면에서 고친 내용이 저장되지 않고, 운영은 파일을 고친 뒤 다시 Import합니다.

### 배포할 때

- **관리용 포트(8081)를 외부에 열지 않습니다.** 토큰 없이 서버 내부 정보를 볼 수 있습니다.
- `docker/prometheus`와 `docker/grafana`의 실행 설정은 로컬용입니다. 로그인 없이 열리므로 서버에서 실행하지 않습니다.
