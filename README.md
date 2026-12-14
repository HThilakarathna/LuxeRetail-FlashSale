# LuxeRetail — Global Flash Sale Platform

Cloud-native e-commerce microservices application built with **Java 21 + Spring Boot 4**, **Spring Cloud Netflix Eureka**, **PostgreSQL 17**, **React 19 + Vite**, **Docker**, and **GitHub Actions DevSecOps**.

---

## Architecture Overview

| Service | Port | Responsibility |
| :--- | :---: | :--- |
| `discovery-server` | `8761` | Spring Cloud Netflix Eureka service registry |
| `product-service` | `8081` | Product catalogue, categories, descriptions, and Admin CRUD |
| `inventory-service` | `8082` | Stock availability, two-phase atomic reservations (`X-Internal-Key`), Admin stock control |
| `order-service` | `8083` | JWT-protected checkout, Resilience4j circuit breaker, order history & Admin status updates |
| `user-service` | `8084` | BCrypt registration/login, HS256 JWT issuance (`CUSTOMER` / `ADMIN`), profile & Admin user management |
| `flash-sale-service` | `8085` | Time-bounded flash sale campaigns & Admin offer management |
| `frontend` | `5173` | React 19 + Vite responsive storefront & role-based Admin Console |

---

## Local Development Setup

### Prerequisites
- **Java 21**
- **Node.js 20+** and **npm**
- **Docker Desktop** (or local PostgreSQL 17)

### 1. Start PostgreSQL & Seed Databases
Initialize the 5 service databases (`product_db`, `inventory_db`, `order_db`, `user_db`, `flashsale_db`) using the SQL files in `database/schema/` and `database/seed/`.

### 2. Configure Environment Variables
Backend services require:
- `DB_PASSWORD` — PostgreSQL password
- `JWT_SECRET` — Base64-encoded 256-bit (32+ byte) HMAC-SHA256 secret
- `INTERNAL_API_KEY` — Base64-encoded 256-bit (32+ byte) key shared between `order-service` and `inventory-service`
- `ADMIN_BOOTSTRAP_EMAIL` *(optional)* — Comma-separated email(s) promoted to `ADMIN` on registration/login
- `CORS_ALLOWED_ORIGINS` *(optional, defaults to `http://localhost:5173,http://127.0.0.1:5173`)*

Frontend (`frontend/.env`):
```bash
cp frontend/.env.example frontend/.env
```
- For **local development**, keep `VITE_API_BASE_URL=/api` (Vite proxies `/api/*` to ports `8081`–`8085`).
- For **AWS API Gateway**, set `VITE_API_BASE_URL=https://<api-id>.execute-api.<region>.amazonaws.com/api`.

### 3. Build & Run Backend Services
```powershell
./discovery-server/mvnw.cmd -B clean verify
```
Start `discovery-server` first (`8761`), then start `product-service`, `inventory-service`, `order-service`, `user-service`, and `flash-sale-service`.

### 4. Run React Frontend
```powershell
cd frontend
npm install
npm run dev
```
Open `http://localhost:5173`.

---

## Security & Testing

- **Backend tests:** `mvnw -B clean verify` (JUnit 5 + Mockito + Spring Security MockMvc + JaCoCo)
- **Frontend lint & production build:** `npm run lint && npm run build`
- **Frontend dependency audit:** `npm audit`
- **CI/CD:** `.github/workflows/ci.yml` runs Maven verify, SonarQube Quality Gate, Docker builds, Trivy `HIGH,CRITICAL` scans, and OIDC ECR publishing.
