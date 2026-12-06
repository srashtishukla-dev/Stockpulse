# StockPulse

StockPulse is an event-driven inventory and order management application with two independently runnable Spring Boot services, separate PostgreSQL databases, Kafka messaging, and a React/Vite dashboard.

## Features and architecture

- Product catalog and inventory administration with prices, search, category/status filters, and stock-level summaries.
- Database-seeded sample catalog, inserted only when the inventory database is empty.
- Orders flow asynchronously through Kafka; inventory reservations use a database row lock and processed-order receipts to prevent overselling and duplicate deductions.
- Inventory changes require the configured ADMIN account using HTTP Basic authentication. Catalog and order endpoints are otherwise public.
- PostgreSQL data persists in the named `postgres_data` volume.
- Compose services restart unless explicitly stopped; Java service containers run as an unprivileged user.

```mermaid
flowchart LR
  Browser -->|same-origin /api| Web[Nginx frontend]
  Web --> Orders[Order Service]
  Web --> Inventory[Inventory Service]
  Orders --> OrderDB[(orderdb)]
  Inventory --> InventoryDB[(inventorydb)]
  Orders -->|OrderCreated| Kafka[(Kafka)]
  Kafka --> Inventory
  Inventory -->|OrderStatusUpdated| Kafka
  Kafka --> Orders
```

The project intentionally contains two services, not a User Service. It does not currently implement customer registration/login, JWT authentication, customer-owned order access, or private order endpoints. Orders and product reads are public. See [architecture](docs/architecture.md), [API documentation](docs/api-documentation.md), [database design](docs/database-design.md), and [testing](docs/testing.md) for implementation details and limitations.

**Technology:** Java 21, Spring Boot, Spring Data JPA, Spring Kafka, PostgreSQL, React 18, Vite, Docker Compose, and GitHub Actions.

## Screenshots

No screenshots are included in this repository yet.

## Future improvements

- Add customer identity and authorization, including ownership checks for order history.
- Introduce a transactional outbox and managed database migrations before operating as a production service.
- Add end-to-end tests for the full Compose stack and a frontend component test/lint setup.
- Deploy with TLS, secured managed PostgreSQL/Kafka, monitoring, backups, and credential rotation.

## Project structure

```text
StockPulse/
  frontend/
  services/
    order-service/
    inventory-service/
  infrastructure/postgres/init/
  docs/
  .github/workflows/
  docker-compose.yml
```

## Run the complete stack with Docker Compose

Requirements: Docker Desktop (or Docker Engine) with the Compose plugin.

From the project root:

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
# Set required database, dashboard and administrator credentials in .env before starting.
docker compose up --build -d
docker compose ps
```

For local use, set `POSTGRES_PASSWORD`, `ADMIN_PASSWORD`, and `FRONTEND_ORIGIN=http://localhost:3000`. Open the dashboard at <http://localhost:3000>. Services have readiness health checks; the dashboard starts after both APIs are ready. Application records persist in the `postgres_data` volume. Inventory modifications require the environment-configured ADMIN credentials; catalog and order browsing remain available without signing in.

The browser uses same-origin `/api/orders` and `/api/products` URLs. The dashboard's Nginx container forwards these paths to the internal services, so no browser-visible API URL or `localhost` build argument is needed. PostgreSQL, Kafka's host listener, and the direct API host ports bind to loopback only; containers communicate over Compose DNS (`postgres`, `kafka`, and service names).

To follow logs or stop the stack:

```powershell
docker compose logs -f order-service inventory-service
docker compose down
```

`docker compose down` preserves database data. To intentionally reset the local data, remove the named `postgres_data` volume separately.

## Run services locally

Requirements: Java 21, Maven, Node.js 20+, and Docker.

Start only the database and Kafka:

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
# Set POSTGRES_PASSWORD, ADMIN_PASSWORD and FRONTEND_ORIGIN=http://localhost:5173 in .env.
docker compose up -d postgres kafka
docker compose ps
```

Wait until PostgreSQL and Kafka report `healthy`. In each service terminal, set the same database credentials as Compose and use Kafka's loopback listener:

```powershell
$env:DB_PASSWORD = '<same password as .env>'
$env:DB_USERNAME = 'stockpulse'
$env:KAFKA_BOOTSTRAP_SERVERS = 'localhost:29092'
$env:FRONTEND_ORIGIN = 'http://localhost:5173'
mvn spring-boot:run -f services/order-service/pom.xml
```

In another service terminal:

```powershell
$env:DB_PASSWORD = '<same password as .env>'
$env:DB_USERNAME = 'stockpulse'
$env:KAFKA_BOOTSTRAP_SERVERS = 'localhost:29092'
$env:FRONTEND_ORIGIN = 'http://localhost:5173'
$env:ADMIN_USERNAME = 'admin'
$env:ADMIN_PASSWORD = '<same separate administrator password as .env>'
mvn spring-boot:run -f services/inventory-service/pom.xml
```

```powershell
Set-Location frontend
npm ci
npm run dev
```

The local dashboard is at <http://localhost:5173>. Vite proxies `/api/orders` and `/api/products` to the local backend ports.

## API endpoints

All request and response bodies use JSON. IDs are UUIDs.

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/api/orders` | List orders, newest first |
| `GET` | `/api/orders/{id}` | Retrieve an order |
| `POST` | `/api/orders` | Create an order and publish `OrderCreated` |
| `GET` | `/api/products` | List products |
| `GET` | `/api/products/{id}` | Retrieve a product |
| `POST` | `/api/products` | Create a product |
| `PUT` | `/api/products/{id}/stock` | Set on-hand stock |
| `PUT` | `/api/products/{id}` | Edit product details (ADMIN required) |
| `DELETE` | `/api/products/{id}` | Delete a product with zero stock (ADMIN required) |
| `GET` | `/api/products/admin/session` | Validate ADMIN credentials (ADMIN required; returns 204) |
| `GET` | `/actuator/health` on port `8081` | Order service health (loopback only) |
| `GET` | `/actuator/health` on port `8082` | Inventory service health (loopback only) |

For local direct access, use `http://localhost:8081` for the order service and `http://localhost:8082` for inventory. Through the dashboard/reverse proxy, use the same origin (for example `https://stockpulse.example.com/api/orders` and `/api/products`).

Example requests:

```powershell
$token = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("$($env:ADMIN_USERNAME):$($env:ADMIN_PASSWORD)"))
$product = Invoke-RestMethod -Method Post -Uri http://localhost:8082/api/products `
  -Headers @{ Authorization = "Basic $token" } `
  -ContentType 'application/json' `
  -Body '{"sku":"AUDIO-042","name":"Studio Headphones","category":"Audio","price":79.99,"quantityOnHand":12}'

Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/orders `
  -ContentType 'application/json' `
  -Body (@{ productId = $product.id; quantity = 2 } | ConvertTo-Json)
```

Product creation and inventory changes require HTTP Basic authentication using `ADMIN_USERNAME` and `ADMIN_PASSWORD`; the ADMIN password is separate from the PostgreSQL password. A product can only be deleted once its available stock has been set to zero. Order creation returns `PENDING`. The inventory service checks and reserves stock in a database transaction, then publishes `OrderStatusUpdated` with `CONFIRMED` or `REJECTED`; the order API reflects the result shortly afterward. Insufficient stock does not change inventory. The inventory database records each processed order ID, making redelivered events safe against duplicate deductions. Invalid or repeatedly failing Kafka messages are retried and sent to the corresponding `.DLT` topic.

On startup, the inventory service inserts the eight sample products with prices only when the inventory database contains no products. The seeder does not replace existing catalog data. The event monitor is a view derived from persisted order timestamps and status, not a Kafka topic browser.

Kafka topics:

- `order.created` — `OrderCreated` with event ID, order ID, product ID, and quantity.
- `order.status-updated` — `OrderStatusUpdated` with event ID, order ID, product ID, quantity, and status.
- `order.created.DLT` and `order.status-updated.DLT` — messages that fail processing after retries.

## Environment variables

Compose reads overrides from a root `.env` file. `POSTGRES_PASSWORD`, `ADMIN_PASSWORD`, and `FRONTEND_ORIGIN` are required; the checked-in `.env.example` intentionally leaves passwords/origin blank.

| Variable | Default | Description |
|---|---|---|
| `POSTGRES_USER` | `stockpulse` | Database user |
| `POSTGRES_PASSWORD` | **required** | Non-empty PostgreSQL password; there is no Compose fallback |
| `ADMIN_USERNAME` | `admin` | Username for the single inventory administrator |
| `ADMIN_PASSWORD` | **required** | Password for the inventory ADMIN account |
| `POSTGRES_PORT` | `5432` | Host PostgreSQL port (bound to loopback only) |
| `KAFKA_EXTERNAL_PORT` | `29092` | Host Kafka listener port (bound to loopback only) |
| `KAFKA_BOOTSTRAP_SERVERS` | `kafka:9092` | Kafka address reachable from the service containers |
| `ORDER_SERVICE_PORT` | `8081` | Host order API port (bound to loopback only) |
| `INVENTORY_SERVICE_PORT` | `8082` | Host inventory API port (bound to loopback only) |
| `FRONTEND_PORT` | `3000` | Dashboard host port (bound to loopback; terminate TLS at a reverse proxy) |
| `FRONTEND_ORIGIN` | **required** | Exact allowed browser origin, e.g. `https://stockpulse.example.com` |

The Vite frontend has no API URL environment variables; same-origin proxy paths work regardless of deployment hostname. Each backend can also be run outside Compose with `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `KAFKA_BOOTSTRAP_SERVERS`, `SERVER_PORT`, and `FRONTEND_ORIGIN`; the inventory service additionally requires `ADMIN_PASSWORD` and accepts `ADMIN_USERNAME`. Both services accept `ORDER_CREATED_TOPIC` and `ORDER_STATUS_TOPIC`. The default database and Kafka addresses in backend YAML are only for local, non-container development; Compose overrides them with Docker service names. The two services use separate PostgreSQL databases (`orderdb` and `inventorydb`).

## Manual verification

1. Start the stack and create a product with quantity 5 using the example request.
2. Create an order for quantity 3. Poll `GET /api/orders/{id}` until it becomes `CONFIRMED`; the product should have quantity 2.
3. Create an order for quantity 10. It should become `REJECTED`, and product stock should remain 2.
4. Reload the dashboard. Product and order records should remain present.
5. In the dashboard, inspect **Order activity** for persisted order creation and status transitions.
6. Stop and start the Compose stack and verify the data remains.
7. Check `docker compose ps` and each service's `/actuator/health` endpoint.

## CI and deployment

`.github/workflows/ci-cd.yml` runs both Maven verification builds and tests, builds the frontend, validates the Compose configuration, and builds all three application images. It does not publish images or assume deployment credentials.

### Deployment steps

1. Provision a Docker host and clone the repository. Provide a reverse proxy with a DNS name and TLS certificate; route that hostname to `http://127.0.0.1:3000`.
2. Create the production environment file without committing it:

   ```sh
   cp .env.example .env
   ```

3. Set these required values in `.env`:

   ```dotenv
   POSTGRES_PASSWORD=use-a-unique-strong-password
   ADMIN_PASSWORD=use-a-unique-admin-password
   FRONTEND_ORIGIN=https://stockpulse.example.com
   ```

   Replace all example values. Use strong passwords safe in a dotenv file (for example, generated hexadecimal passwords), and set the exact public dashboard origin (scheme and host, no trailing slash). Keep `KAFKA_BOOTSTRAP_SERVERS=kafka:9092` when using the bundled broker. For another broker, set it to an address reachable from both service containers.
4. Start and verify the deployment:

   ```sh
   docker compose up --build -d
   docker compose ps
   docker compose logs --tail=100 order-service inventory-service
   ```

5. Open `https://stockpulse.example.com`. Dashboard API requests share that origin; direct API, database, and Kafka host ports are loopback-only by default. Keep `.env` protected and back up the `postgres_data` volume.

The bundled PostgreSQL and single-node Kafka are suitable for a small single-host deployment, not high availability. Use secured managed services and backups for production-critical data. PostgreSQL initialization SQL runs only when the data volume is first created; it creates `inventorydb` alongside `orderdb`. Existing volumes are not reinitialized, and changing `POSTGRES_PASSWORD` in `.env` does not rotate a password already stored in PostgreSQL. When reusing an existing volume, keep its current password or rotate the database role and Compose value together.
