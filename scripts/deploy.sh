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

# 3-1. Kafka (없을 때만 만듦)
KAFKA=comebackroom-kafka
if ! docker container inspect "$KAFKA" > /dev/null 2>&1; then
  docker run -d --name "$KAFKA" --network "$NETWORK" --restart unless-stopped \
    -v comebackroom-kafka-data:/var/lib/kafka/data \
    --log-opt max-size=10m --log-opt max-file=3 \
    -e KAFKA_NODE_ID=1 \
    -e KAFKA_PROCESS_ROLES=broker,controller \
    -e KAFKA_CONTROLLER_QUORUM_VOTERS=1@localhost:9093 \
    -e KAFKA_LISTENERS=PLAINTEXT://0.0.0.0:9092,CONTROLLER://0.0.0.0:9093 \
    -e KAFKA_ADVERTISED_LISTENERS=PLAINTEXT://comebackroom-kafka:9092 \
    -e KAFKA_CONTROLLER_LISTENER_NAMES=CONTROLLER \
    -e KAFKA_LISTENER_SECURITY_PROTOCOL_MAP=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT \
    -e KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR=1 \
    -e KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR=1 \
    -e KAFKA_TRANSACTION_STATE_LOG_MIN_ISR=1 \
    -e KAFKA_AUTO_CREATE_TOPICS_ENABLE=false \
    -e KAFKA_LOG_DIRS=/var/lib/kafka/data \
    -e KAFKA_LOG_RETENTION_HOURS=72 \
    -e KAFKA_HEAP_OPTS="-Xmx256m -Xms256m" \
    apache/kafka:4.0.0
fi
docker start "$KAFKA" > /dev/null
for i in $(seq 1 30); do
  if docker exec -e KAFKA_HEAP_OPTS="-Xmx64m" "$KAFKA" \
      /opt/kafka/bin/kafka-broker-api-versions.sh --bootstrap-server localhost:9092 > /dev/null 2>&1; then
    break
  fi
  if [ "$i" = 30 ]; then
    echo "Kafka 준비 실패" >&2
    docker logs --tail 100 "$KAFKA" >&2 || true
    exit 1
  fi
  sleep 2
done

# 4. 앱 컨테이너 교체
docker rm -f "$NAME" 2>/dev/null || true
docker run -d --name "$NAME" --network "$NETWORK" --restart unless-stopped -p 8080:8080 --env-file "$ENV_FILE" \
  -e SPRING_PROFILES_ACTIVE=prod -e JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=45" \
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