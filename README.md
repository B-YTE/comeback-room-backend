<div align="center">

# COMEBACK ROOM - Backend

<img width="3840" height="2160" alt="image" src="https://github.com/user-attachments/assets/2ea42555-6e98-4764-b0a9-9f9283a05c87" />

[![Service](https://img.shields.io/badge/Service-comebackroom.vercel.app-FF376F?style=for-the-badge&logo=vercel&logoColor=white)](https://comebackroom.vercel.app)

[![CI](https://github.com/B-YTE/comeback-room-backend/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/B-YTE/comeback-room-backend/actions/workflows/ci.yml)
[![CD](https://github.com/B-YTE/comeback-room-backend/actions/workflows/cd.yml/badge.svg?branch=deploy)](https://github.com/B-YTE/comeback-room-backend/actions/workflows/cd.yml)

</div>

<br />

## 📌 프로젝트 소개

> THE COMEBACK STARTS TOGETHER
> 같이 보는 순간, 컴백은 더 커진다.


| 항목 | 내용 |
| --- | --- |
| 개발 기간 | 2026.09.01 ~ 진행 중 |
| 팀 구성 | 프론트엔드 3명, 백엔드 3명, 디자인 1명 |
| 서비스 | [comebackroom.vercel.app](https://comebackroom.vercel.app) |

<br />

## ✨ 주요 기능

<img width="3840" height="2160" alt="image" src="https://github.com/user-attachments/assets/82b5ff2e-173f-4468-8e61-df671627f621" />

<img width="3840" height="2160" alt="image" src="https://github.com/user-attachments/assets/f0a88f5b-1034-43b3-ba73-23b6d7728479" />

<img width="1920" height="1080" alt="feature-watching-room" src="https://github.com/user-attachments/assets/08def2d2-fa85-438f-b5f5-006367af478c" />

<img width="1920" height="1080" alt="feature-report" src="https://github.com/user-attachments/assets/1acd251f-f0bd-46a6-bc25-20a0f80cebb3" />

<img width="3840" height="2160" alt="image" src="https://github.com/user-attachments/assets/c928109c-5fe6-4117-b7f3-0ba3a17e5d47" />



<br />

## 🔨 기술 스택

| 분류 | 기술 |
| --- | --- |
| Language, Framework | ![Java](https://img.shields.io/badge/Java%2021-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white) ![Spring Boot](https://img.shields.io/badge/Spring%20Boot%204.1-6DB33F?style=for-the-badge&logo=springboot&logoColor=white) ![Spring Security](https://img.shields.io/badge/Spring%20Security-6DB33F?style=for-the-badge&logo=springsecurity&logoColor=white) ![Spring Data JPA](https://img.shields.io/badge/Spring%20Data%20JPA-6DB33F?style=for-the-badge&logo=spring&logoColor=white) ![Querydsl](https://img.shields.io/badge/Querydsl%207.7-0769AD?style=for-the-badge) ![JWT](https://img.shields.io/badge/JWT-000000?style=for-the-badge&logo=jsonwebtokens&logoColor=white) |
| Database, Cache | ![PostgreSQL](https://img.shields.io/badge/PostgreSQL%2017-4169E1?style=for-the-badge&logo=postgresql&logoColor=white) ![Flyway](https://img.shields.io/badge/Flyway-CC0200?style=for-the-badge&logo=flyway&logoColor=white) ![Redis](https://img.shields.io/badge/Redis%207-FF4438?style=for-the-badge&logo=redis&logoColor=white) ![Valkey](https://img.shields.io/badge/Valkey%208-6983FF?style=for-the-badge) |
| Messaging, Realtime | ![Apache Kafka](https://img.shields.io/badge/Apache%20Kafka%204.0-231F20?style=for-the-badge&logo=apachekafka&logoColor=white) ![STOMP](https://img.shields.io/badge/STOMP%20over%20WebSocket-010101?style=for-the-badge) ![SSE](https://img.shields.io/badge/Server--Sent%20Events-4B32C3?style=for-the-badge) |
| Infra, DevOps | ![Docker](https://img.shields.io/badge/Docker-2496ED?style=for-the-badge&logo=docker&logoColor=white) ![GitHub Actions](https://img.shields.io/badge/GitHub%20Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white) ![Amazon EC2](https://img.shields.io/badge/Amazon%20EC2-FF9900?style=for-the-badge) ![Amazon RDS](https://img.shields.io/badge/Amazon%20RDS-527FFF?style=for-the-badge) ![Amazon ECR](https://img.shields.io/badge/Amazon%20ECR-FF9900?style=for-the-badge) ![Parameter Store](https://img.shields.io/badge/SSM%20Parameter%20Store-E7157B?style=for-the-badge) ![CloudWatch Logs](https://img.shields.io/badge/CloudWatch%20Logs-E7157B?style=for-the-badge) ![Render](https://img.shields.io/badge/Render-000000?style=for-the-badge&logo=render&logoColor=white) |
| Test, Build | ![JUnit](https://img.shields.io/badge/JUnit%206-25A162?style=for-the-badge&logo=junit5&logoColor=white) ![Testcontainers](https://img.shields.io/badge/Testcontainers-291A3F?style=for-the-badge) ![JaCoCo](https://img.shields.io/badge/JaCoCo-C21325?style=for-the-badge) ![Gradle](https://img.shields.io/badge/Gradle-02303A?style=for-the-badge&logo=gradle&logoColor=white) |
| External API | ![YouTube Data API](https://img.shields.io/badge/YouTube%20Data%20API-FF0000?style=for-the-badge&logo=youtube&logoColor=white) |

<br />

## 🧱 시스템 아키텍처

<img width="1920" height="1080" alt="architecture" src="https://github.com/user-attachments/assets/2d60fe51-d234-4ae4-bfcf-a8155981baca" />

- 클라이언트는 REST, STOMP, SSE로 Spring Boot 서버와 통신합니다.
- 운영 서버는 EC2 한 대의 Docker 네트워크 안에서 앱, Kafka, Valkey 컨테이너를 함께 실행합니다. DB는 Amazon RDS(PostgreSQL 17)를 사용합니다.
- 운영 환경 변수는 Parameter Store에서 읽어 오고, 앱 로그는 CloudWatch Logs로 보냅니다.
- `deploy` 브랜치에 push하면 GitHub Actions가 이미지를 ECR에 올리고 SSM Run Command로 EC2에 배포합니다.

<br />

## 📚 ERD

<img width="2068" height="1840" alt="Untitled" src="https://github.com/user-attachments/assets/97205e82-33dd-4971-b144-294f497fc331" />


<br />

## 👥 팀원

<table>
  <tr>
    <td align="center"><img src="https://github.com/nomellc.png" width="100" /></td>
    <td align="center"><img src="https://github.com/RockScissors.png" width="100" /></td>
    <td align="center"><img src="https://github.com/ZinYan.png" width="100" /></td>
  </tr>
  <tr>
    <td align="center"><a href="https://github.com/nomellc"><strong>@nomellc</strong></a></td>
    <td align="center"><a href="https://github.com/RockScissors"><strong>@RockScissors</strong></a></td>
    <td align="center"><a href="https://github.com/ZinYan"><strong>@ZinYan</strong></a></td>
  </tr>
  <tr>
    <td align="center">정유진</td>
    <td align="center">전채연</td>
    <td align="center">진웨이얀</td>
  </tr>
  <tr>
    <td align="center">Kafka 기반 실시간 메시지 처리 구성,<br>채팅, 리액션, 투표, 알림, 리포트 API 구현,<br>AWS 배포 및 CD 구축</td>
    <td align="center">SpringBoot 초기 세팅 및 CI 구축,<br>시청방 API 및  WebSocket 접속 관리</td>
    <td align="center">인증 및 인가 공통 기반 구현,<br>회원 인증과 계정 관리<br>Render 배포</td>
  </tr>
</table>

<br />


## 🚀 로컬 실행

### 준비물

- **JDK 21**
- **Docker**: 로컬 PostgreSQL, Kafka, Redis 실행과 테스트에 필요합니다.

### 1. 환경 변수 파일 만들기

```bash
cp .env.example .env
```

`.env`는 docker compose와 애플리케이션이 함께 읽습니다.

### 2. 로컬 인프라 실행

```bash
docker compose up -d
```

| 컨테이너 | 이미지 | 포트 | 용도 |
| --- | --- | --- | --- |
| `comebackroom-postgres` | `postgres:17` | 5432 | DB |
| `comebackroom-kafka` | `apache/kafka:4.0.0` | 9092 | 메시지 브로커 |
| `comebackroom-redis` | `redis:7` | 6379 | WebSocket ticket, 접속 상태 |

### 3. 서버 실행

```bash
./gradlew bootRun
```

- 기본 프로필은 `local`, 포트는 **8080**입니다.
- 서버가 처음 뜰 때 Flyway가 `src/main/resources/db/migration`의 스크립트로 테이블을 만듭니다.
- Kafka 토픽(`room-activity`, `room-activity-dlt`)도 서버가 시작할 때 만들어집니다.

### 4. 동작 확인

```bash
curl http://localhost:8080/actuator/health
# 기대 출력: {"status":"UP"}
```

<br />

## 🧪 테스트와 빌드

### 테스트

```bash
./gradlew test
```

> **실행 전에 Docker가 켜져 있어야 합니다.** 테스트는 Testcontainers로 PostgreSQL 17, Redis 7, Kafka 컨테이너를 띄워 검증합니다.

- 테스트가 끝나면 JaCoCo 커버리지 리포트가 자동으로 만들어집니다.
- 리포트 위치: `build/reports/jacoco/test/html/index.html`
- 테스트 환경에서는 스케줄러가 꺼져 있습니다(`app.scheduling.enabled=false`).

### 빌드

```bash
./gradlew build                 # 컴파일 + 테스트 + 패키징
java -jar build/libs/app.jar    # 실행 가능한 JAR 실행
```

PR을 올리거나 `develop`에 push하면 GitHub Actions CI가 같은 `./gradlew build`를 실행합니다.

<br />
