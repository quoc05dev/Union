# Union

Mạng kết nối sinh viên trong trường (18+): hẹn hò, kết bạn, tìm bạn học và bảng tin trường. Bắt đầu tại UNETI.

Tài liệu dự án nằm trong [`docs/`](docs/):

- [`docs/project-overview.md`](docs/project-overview.md) – mô tả sản phẩm, phạm vi MVP, lộ trình
- [`docs/architecture.md`](docs/architecture.md) – kiến trúc, luồng hoạt động, danh sách API
- [`docs/schema.sql`](docs/schema.sql) – schema PostgreSQL 16 (nguồn của Flyway `V1__init.sql`)
- [`docs/data-retention.md`](docs/data-retention.md) – quy định xóa và lưu trữ dữ liệu
- [`docs/runbook.md`](docs/runbook.md) – quy trình khôi phục sự cố
- [`docs/decisions.md`](docs/decisions.md) – danh sách quyết định thiết kế (ADR)

## Cấu trúc repo

```
backend/   Spring Boot 3 (Java 21) – modular monolith, gói theo module + internal/
deploy/    docker-compose.yml, Caddyfile, .env.example
web/       Next.js (App Router, TypeScript)
docs/      tài liệu thiết kế
```

## Yêu cầu

- JDK 21 trở lên (build đặt `release 21`), Maven 3.9+
- Node.js 22+, npm
- Docker + Docker Compose (cho PostgreSQL 16 và Redis)

## Chạy local

### 1. Hạ tầng (PostgreSQL + Redis)

```bash
cd deploy
cp .env.example .env
docker compose -p union -f docker-compose.yml -f docker-compose.dev.yml up -d db redis
```

`docker-compose.dev.yml` chỉ mở cổng 5432/6379 trên `127.0.0.1` cho API chạy local; không dùng file này khi triển khai VPS. API local đọc cấu hình mặc định trong `backend/src/main/resources/application.yml` (khớp với `.env.example`). Nếu 5432 hoặc 6379 đang bị chương trình khác chiếm, sửa `DB_PORT`/`REDIS_PORT` trong `deploy/.env` rồi đặt cùng biến môi trường đó khi chạy `mvn spring-boot:run`.

### 2. Backend

```bash
cd backend
mvn test          # có test kiểm tra ranh giới module (Spring Modulith verify)
mvn spring-boot:run
```

Flyway tự chạy migration `V1__init.sql` khi khởi động. Kiểm tra: `http://localhost:8080/actuator/health`, `http://localhost:8080/v3/api-docs`.

### 3. Web

```bash
cd web
npm install
npm run dev
```

## Quy ước module backend

Mỗi module nằm trong `vn.union.<module>` và có hai tầng:

- `vn.union.<module>` – public API: interface service, DTO dùng chung, event.
- `vn.union.<module>.internal` – controller, service, repository, entity; module khác không được import.

Test `ModularityTests` chạy `ApplicationModules.verify()` sẽ fail nếu vi phạm ranh giới hoặc có phụ thuộc vòng.

## Triển khai (khi có VPS)

```bash
cd deploy
docker compose pull
docker compose up -d
```

Quy trình khôi phục và rollback: xem [`docs/runbook.md`](docs/runbook.md).
