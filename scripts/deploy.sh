#!/usr/bin/env bash
# 운영 서버에서 새 이미지로 배포. 정상으로 켜지지 않으면 이전 태그로 되돌림
# 사용법: bash scripts/deploy.sh <app|frontend> <이미지 태그>
# GitHub Actions 로그는 누구나 볼 수 있으므로 앱 로그나 .env 내용을 출력하지 않음
set -euo pipefail

cd "$(dirname "$0")/.."

service="${1:-}"
tag="${2:-}"

case "$service" in
  app) tag_name=IMAGE_TAG ;;
  frontend) tag_name=FRONTEND_IMAGE_TAG ;;
  *) echo "배포할 대상은 app 또는 frontend로 적어 주세요." >&2; exit 1 ;;
esac

if [[ ! "$tag" =~ ^[0-9a-f]{7}$ ]]; then
  echo "이미지 태그는 커밋 번호 앞 7자리로 적어 주세요." >&2
  exit 1
fi

# 백엔드와 프론트엔드를 동시에 배포하면 서로의 .env 변경이 섞일 수 있어 한 번에 하나만 실행
exec 9> .deploy.lock
if ! flock --wait 300 9; then
  echo "다른 배포가 끝나지 않아 중단합니다." >&2
  exit 1
fi

previous="$(sed -n "s/^${tag_name}=//p" .env)"
if [[ -z "$previous" ]]; then
  echo ".env에 ${tag_name} 값이 없습니다." >&2
  exit 1
fi

change_tag() {
  sed -i "s/^${tag_name}=.*/${tag_name}=$1/" .env
}

start() {
  docker compose up -d --wait --wait-timeout 180
}

echo "${service}: ${previous} → ${tag}"

# 이미지를 받지 못하면 .env와 실행 중인 서비스를 그대로 두고 중단
env "${tag_name}=${tag}" docker compose pull --quiet "$service"

change_tag "$tag"
if start; then
  echo "배포했습니다: ${service} ${tag}"
  exit 0
fi

if [[ "$previous" == "$tag" ]]; then
  echo "정상으로 켜지지 않았습니다. 같은 태그라 되돌릴 버전이 없습니다." >&2
  exit 1
fi

echo "정상으로 켜지지 않아 이전 태그로 되돌립니다: ${previous}" >&2
change_tag "$previous"
if start; then
  echo "이전 태그로 되돌렸습니다: ${service} ${previous}" >&2
else
  echo "되돌린 뒤에도 정상으로 켜지지 않습니다. 서버에서 직접 확인해 주세요." >&2
fi
exit 1
