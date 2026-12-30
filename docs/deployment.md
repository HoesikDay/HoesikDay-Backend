## 배포

```
                             ┌─> frontend (Next.js)
사용자 ─HTTPS─> [EC2] nginx ─┴─> app ─┬─> redis, kafka
                                      └─> [RDS] PostgreSQL + PostGIS
```
## 다시 배포하기

### 백엔드

1. `develop` → `main` PR을 **Create a merge commit**으로 머지합니다. GitHub Actions의 "배포"가 이미지를 만들어 GHCR에 올립니다.
2. Actions 탭에서 실행 중인 "배포"를 열고 **Review deployments > production > Approve and deploy**를 누릅니다. 승인하기 전에는 서버가 바뀌지 않습니다.

승인하면 서버에서 [`scripts/deploy.sh`](../scripts/deploy.sh)를 실행합니다.

- 최신 Compose 설정과 새 이미지를 받아 `.env`의 `IMAGE_TAG`를 바꾸고 다시 실행합니다. 백엔드가 켜지는 동안(약 10~30초) API가 502로 응답합니다.
- 3분 안에 정상으로 켜지지 않으면 이전 태그로 되돌리고 배포를 실패로 표시합니다.
- 이미지 태그는 `main` 커밋 번호의 앞 7자리입니다.
- `docker/nginx`가 바뀌었으면 서버에서 `docker compose up -d --force-recreate nginx`도 실행합니다.
- **Actions 로그는 누구나 볼 수 있으므로** 스크립트에서 앱 로그나 `.env` 내용을 출력하지 않습니다.

### 프론트엔드

`main`에 머지하면 이미지까지만 자동으로 만듭니다. Actions 실행 결과에 나온 태그로 EC2에서 실행합니다.

```bash
cd ~/HoesikDay-Backend
git pull
bash scripts/deploy.sh frontend <태그>
```

## 이전 버전으로 되돌리기

켜지지 않는 버전은 자동으로 되돌아갑니다. 켜졌지만 기능에 문제가 있으면 EC2에서 이전 태그로 다시 배포합니다.

```bash
cd ~/HoesikDay-Backend
bash scripts/deploy.sh app <이전 태그>      # 프론트엔드는 app 대신 frontend
```

- 이전 태그는 `docker images`나 GitHub의 Packages에서 확인합니다.
- **DB는 되돌아가지 않습니다.** 자동으로 되돌릴 때도 같습니다. 새 버전이 추가한 컬럼은 남습니다. 새 컬럼이 `NOT NULL`이면 이전 버전에서 저장이 실패할 수 있습니다.
- `schema.sql`로 컬럼이나 테이블을 지운 배포는 이미지만으로 되돌릴 수 없습니다. 배포 전에 RDS 스냅샷을 만들어 둡니다.

## 상태 확인

모두 EC2의 `~/HoesikDay-Backend`에서 실행합니다.

| 확인 | 명령 |
|---|---|
| 컨테이너 상태 | `docker compose ps` |
| 앱 로그 | `docker compose logs -f --tail 100 app` (프론트엔드는 `frontend`) |
| 접속 로그 | `docker compose logs -f --tail 100 nginx` |
| 메모리 사용량 | `docker stats --no-stream` |
| 디스크 사용량 | `df -h /` |
| 쓰지 않는 이미지 삭제 | `docker image prune -a` |

보내지 못한 알림(DLT)은 이렇게 확인합니다.

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:9092 \
  --topic room-notifications-dlt --from-beginning --timeout-ms 5000 --formatter-property print.headers=true
```

> `docker compose down -v`는 인증서와 Redis, Kafka 데이터를 지우므로 실행하지 않습니다.

## 처음 한 번만 하는 설정

### 1. AWS

요금이 나오기 시작하므로 **예산 알림(AWS Budgets)을 가장 먼저** 설정합니다.

| 항목 | 설정 |
|---|---|
| 리전 | 서울 (`ap-northeast-2`) |
| EC2 | Ubuntu 26.04 LTS **ARM(64비트)**, `t4g.medium`, gp3 30GB, 탄력적 IP 연결 |
| RDS | PostgreSQL 17, `db.t4g.micro`, gp3 20GB, 단일 AZ, 초기 데이터베이스 이름 `hoesikday`, 자동 백업 7일 |

EC2를 만들 때 **키 페어**를 꼭 선택합니다. 나중에 추가하기 어려워 빠뜨리면 다시 만들어야 합니다.

EC2와 RDS는 같은 VPC에 만들고, RDS의 **퍼블릭 액세스는 "아니요"** 로 설정합니다.

보안 그룹에는 아래 포트만 엽니다. 8080, 8081, 6379, 9092는 열지 않습니다.

| 대상 | 포트 | 허용할 곳 |
|---|---|---|
| EC2 | 80, 443 | 전체 (`0.0.0.0/0`) |
| EC2 | 22 | 내 IP |
| RDS | 5432 | EC2의 보안 그룹 |

도메인 관리 화면에서 `@`(프론트엔드)와 `api`(백엔드) A 레코드를 EC2의 탄력적 IP로 연결합니다. `nslookup <도메인>`과 `nslookup api.<도메인>`에 그 IP가 나오면 다음으로 넘어갑니다.

### 2. GitHub: 이미지 저장소 설정

이미지를 한 번 올린 뒤 조직의 Packages에서 `backend`, `frontend`를 각각 설정합니다.

- **공개 범위**: Public으로 바꾸면 EC2에서 로그인 없이 받을 수 있습니다. 이미지에는 비밀번호와 키가 없습니다.
- **쓰기 권한**: Package settings > Manage Actions access에 해당 저장소를 `Write`로 추가합니다. PC에서 먼저 올린 패키지는 이 설정이 없으면 Actions에서 올릴 때 권한 오류가 납니다.

프론트엔드 이미지에 들어가는 주소는 프론트엔드 저장소의 README를 봅니다.

### 3. EC2: Docker 설치, 저장소 받기

```bash
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER               # 다시 접속하면 적용
git clone -b main https://github.com/HoesikDay/HoesikDay-Backend.git
```

### 4. EC2: `.env` 작성

`~/HoesikDay-Backend/.env`를 만들고 `chmod 600 .env`로 다른 사용자가 읽지 못하게 합니다.

```bash
# 서버에서는 항상 운영용 Compose를 사용 (매번 -f를 붙이지 않아도 됨)
COMPOSE_FILE=docker-compose.prod.yml
IMAGE_TAG=
FRONTEND_IMAGE_TAG=
WEB_DOMAIN=
API_DOMAIN=
FRONTEND_ORIGIN=

DB_HOST=
POSTGRES_DB=hoesikday
POSTGRES_USER=
POSTGRES_PASSWORD=
REDIS_PASSWORD=

JUSO_SEARCH_API_KEY=
JUSO_COORD_API_KEY=
KAKAO_REST_API_KEY=
DATA_GO_KR_SERVICE_KEY=
VAPID_PUBLIC_KEY=
VAPID_PRIVATE_KEY=
VAPID_SUBJECT=

# 지표를 보낼 Grafana Cloud (monitoring.md의 "운영 서버")
GRAFANA_CLOUD_METRICS_URL=
GRAFANA_CLOUD_METRICS_USER=
GRAFANA_CLOUD_METRICS_TOKEN=
```

- `WEB_DOMAIN`, `API_DOMAIN`은 `https://` 없이(`example.com`, `api.example.com`), `FRONTEND_ORIGIN`은 `https://`를 붙이고 끝의 `/` 없이(`https://example.com`) 적습니다.
- `DB_HOST`는 RDS의 엔드포인트입니다.
- 값에 `$`가 있으면 작은따옴표로 감쌉니다. 감싸지 않으면 변수로 처리해 값이 달라집니다.
- DB, Redis 비밀번호는 로컬과 다른 값으로 새로 만듭니다.
- 빠진 값이 있으면 실행되지 않고 변수 이름이 표시됩니다. `GRAFANA_CLOUD_`로 시작하는 값은 앱과 관계없어 빠져도 배포됩니다.

### 5. EC2: RDS에 확장 설치

앱이 테이블을 만들기 전에 있어야 합니다.

```bash
docker run --rm -it postgres:17-alpine psql -h <RDS 엔드포인트> -U <POSTGRES_USER> -d hoesikday \
  -c "CREATE EXTENSION IF NOT EXISTS postgis" -c "CREATE EXTENSION IF NOT EXISTS pg_trgm"
```

### 6. EC2: HTTPS 인증서 발급

nginx는 인증서가 있어야 켜지므로 먼저 발급받습니다. `<WEB_DOMAIN>`과 `<API_DOMAIN>`에 한 번씩 실행합니다.

```bash
docker compose run --rm -p 80:80 --entrypoint certbot certbot \
  certonly --standalone --agree-tos --register-unsafely-without-email -d <도메인>
```

이후에는 `certbot` 컨테이너가 자동으로 갱신합니다.

### 7. EC2: 실행

```bash
docker compose up -d --wait
curl -I https://<WEB_DOMAIN>
curl -I https://<API_DOMAIN>/swagger-ui.html
docker compose exec certbot certbot renew --webroot -w /var/www/certbot --dry-run --no-random-sleep-on-renew   # 자동 갱신 시험
```

### 8. PC: 데이터 적재

RDS는 외부에서 접속할 수 없어 EC2를 거치는 SSH 터널을 사용합니다. 터미널 하나에서 터널을 켜 둡니다.

```bash
ssh -i <키 파일> -N -L 15432:<RDS 엔드포인트>:5432 ubuntu@<EC2 IP>
```

**새 PowerShell 창**을 열어 프로젝트 루트에서 실행합니다. 정제한 파일을 준비하는 방법은 [데이터 적재](data-loading.md)를 봅니다.

```powershell
$env:DB_HOST = 'localhost'
$env:DB_PORT = '15432'
$env:POSTGRES_DB = 'hoesikday'
$env:POSTGRES_USER = '<운영 DB 계정>'
$env:POSTGRES_PASSWORD = '<운영 DB 비밀번호>'

./gradlew bootRun --args='--spring.profiles.active=load-restaurants --scheduling.enabled=false --spring.kafka.listener.auto-startup=false'
./gradlew bootRun --args='--spring.profiles.active=load-stations --scheduling.enabled=false --spring.kafka.listener.auto-startup=false'
./gradlew bootRun --args='--spring.profiles.active=load-subway-edges --scheduling.enabled=false --spring.kafka.listener.auto-startup=false'
```

- **뒤의 두 옵션을 빼지 않습니다.** 빼면 PC가 운영 알림을 로컬 Kafka로 보내 사용자가 알림을 받지 못할 수 있습니다.
- **끝나면 PowerShell 창을 닫습니다.** 그 창에서 `bootRun`을 실행하면 운영 DB에 연결됩니다.
- 적재한 뒤 EC2에서 `docker compose restart app`을 실행해야 추천 동네, 이동 시간, 막차에 반영됩니다.

### 9. AWS, GitHub: 자동 배포 연결

GitHub Actions가 AWS SSM으로 서버에 배포 명령을 보냅니다. SSH 포트를 추가로 열거나 AWS 액세스 키를 GitHub에 저장하지 않습니다.

**EC2가 명령을 받도록 설정**

1. IAM에서 신뢰할 대상이 EC2인 역할을 만들고 `AmazonSSMManagedInstanceCore` 정책을 연결합니다.
2. EC2 인스턴스의 작업 > 보안 > IAM 역할 수정에서 이 역할을 연결합니다.
3. Systems Manager의 Fleet Manager에 인스턴스가 온라인으로 나오는지 확인합니다.

**GitHub Actions가 사용할 역할**

1. IAM > 자격 증명 공급자에 OpenID Connect를 추가합니다. URL은 `https://token.actions.githubusercontent.com`, 대상은 `sts.amazonaws.com`입니다.
2. 아래 신뢰 정책과 권한 정책으로 역할을 만듭니다. `production` 환경에서 실행한 이 저장소의 워크플로만 사용할 수 있습니다.

신뢰 정책 (`sub`의 숫자는 조직과 저장소의 고유 번호):

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Principal": { "Federated": "arn:aws:iam::<AWS 계정 ID>:oidc-provider/token.actions.githubusercontent.com" },
      "Action": "sts:AssumeRoleWithWebIdentity",
      "Condition": {
        "StringEquals": {
          "token.actions.githubusercontent.com:aud": "sts.amazonaws.com",
          "token.actions.githubusercontent.com:sub": "repo:HoesikDay@363392462/HoesikDay-Backend@1478881194:environment:production"
        }
      }
    }
  ]
}
```

권한 정책:

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": "ssm:SendCommand",
      "Resource": [
        "arn:aws:ec2:ap-northeast-2:<AWS 계정 ID>:instance/<인스턴스 ID>",
        "arn:aws:ssm:ap-northeast-2::document/AWS-RunShellScript"
      ]
    },
    {
      "Effect": "Allow",
      "Action": "ssm:GetCommandInvocation",
      "Resource": "*"
    }
  ]
}
```

**GitHub 저장소 설정** (Settings > Environments > `production`)

- **Required reviewers**에 승인할 사람을 추가합니다. 혼자 승인하려면 "Prevent self-review"는 끕니다.
- **Deployment branches and tags**는 `main`만 허용합니다. 이 역할은 서버에서 관리자 권한으로 명령을 실행할 수 있으므로 반드시 제한합니다.
- **Environment secrets**에 `AWS_DEPLOY_ROLE_ARN`(역할 ARN), `EC2_INSTANCE_ID`(인스턴스 ID)를 등록합니다.
