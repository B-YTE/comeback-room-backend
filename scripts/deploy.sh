#!/usr/bin/env bash
set -euo pipefail

TAG="${1:?사용법: deploy.sh <이미지 태그>}"
REGION=ap-northeast-2
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
REGISTRY="${ACCOUNT_ID}.dkr.ecr.${REGION}.amazonaws.com"
IMAGE="${REGISTRY}/comebackroom-backend:${TAG}"
ENV_FILE=/opt/comebackroom/app.env
NAME=comebackroom-app
NETWORK=comebackroom
VALKEY=comebackroom-valkey

# 1. Parameter Store -> 환경변수 파일
aws ssm get-parameters-by-path --region "$REGION" --path /comebackroom/prod --with-decryption \
  --query 'Parameters[].[Name,Value]' --output text \
  | awk -F'\t' '{ n = $1; sub(/^.*\//, "", n); print n "=" $2 }' > "${ENV_FILE}.new"
chmod 600 "${ENV_FILE}.new"
mv "${ENV_FILE}.new" "$ENV_FILE"

# 2. 이미지 받기
aws ecr get-login-password --region "$REGION" | docker login --username AWS --password-stdin "$REGISTRY"
docker pull "$IMAGE"

# 3. Docker 네트워크와 Valkey (없을 때만 만듦)
docker network inspect "$NETWORK" > /dev/null 2>&1 || docker network create "$NETWORK"
if ! docker container inspect "$VALKEY" > /dev/null 2>&1; then
  docker run -d --name "$VALKEY" --network "$NETWORK" --restart unless-stopped \
    valkey/valkey:8 valkey-server --save "" --appendonly no --protected-mode no \
    --maxmemory 128mb --maxmemory-policy noeviction
fi
docker start "$VALKEY" > /dev/null

# 4. 앱 컨테이너 교체
docker rm -f "$NAME" 2>/dev/null || true
docker run -d --name "$NAME" --network "$NETWORK" --restart unless-stopped -p 8080:8080 --env-file "$ENV_FILE" \
  -e SPRING_PROFILES_ACTIVE=prod -e JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=55" \
  --log-driver awslogs --log-opt awslogs-region="$REGION" --log-opt awslogs-group=/comebackroom/prod/app \
  --log-opt awslogs-stream="${NAME}-${TAG}" "$IMAGE"

# 5. 헬스 체크 (최대 3분)
for _ in $(seq 1 36); do
  if curl -fsS http://localhost:8080/actuator/health > /dev/null; then
    echo "배포 성공: $IMAGE"
    docker image prune -af --filter "until=168h" > /dev/null || true
    exit 0
  fi
  sleep 5
done

echo "헬스 체크 실패: $IMAGE" >&2
docker logs --tail 200 "$NAME" >&2 || true
exit 1