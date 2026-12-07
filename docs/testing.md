# Testing and validation

## Automated checks

The GitHub Actions workflow uses Java 21 and Node.js 22. It runs `mvn verify` for each of the three services, runs frontend lint and production build, validates Compose interpolation, and builds all three backend images plus the frontend image. It does not deploy the application.

From the project root:

```powershell
mvn -B verify -f services/order-service/pom.xml
mvn -B verify -f services/inventory-service/pom.xml
mvn -B verify -f services/user-service/pom.xml
Set-Location frontend
npm ci
npm run lint
npm run build
Set-Location ..
docker compose config --quiet
```

Order tests cover status transitions, event publication/failure, role restrictions, customer order filtering, and cross-customer lookup rejection. Inventory tests cover stock reservation/idempotency, product updates, seed data, paginated product search/filtering and metadata, JWT-protected ADMIN mutations/analytics, and CORS. User tests cover registration, duplicate email, BCrypt hashing, customer/admin login, JWT issue/validation/tampering, profile authorization, and configured ADMIN initialization.

Most tests use mocks and MockMvc; inventory repository paging/filtering tests use an isolated H2 database. The suite does not start a real PostgreSQL/Kafka integration environment. The Compose workflow builds images and validates configuration, but does not run a full end-to-end stack in CI.

## Manual end-to-end check

1. Configure `.env` with the required database/admin values, a strong shared `JWT_SECRET` (at least 32 bytes), and `FRONTEND_ORIGIN`. Preserve the existing PostgreSQL password and volume.
2. Run `docker compose up --build -d` and confirm all services, including `user-db-init`, become healthy with `docker compose ps`.
3. Register a customer from the dashboard, place an order within available stock, then verify the order confirms and stock decreases once.
4. Sign in as a second customer and verify the first customer's order is not listed and direct lookup returns `404`.
5. Try an order above available stock; verify it is rejected and inventory remains unchanged.
6. Sign in as ADMIN and verify product CRUD, analytics, and the all-orders view. Confirm a customer token receives `403` for inventory writes and analytics.
7. Remove only temporary test products after setting their stock to zero. Do not remove the PostgreSQL volume or run `docker compose down -v`.

Any end-to-end result should be recorded from the actual environment; unit tests do not establish container health or production deployment.
