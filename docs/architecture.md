# Architecture

StockPulse has three Spring Boot services, a React/Vite dashboard served by Nginx, one Kafka broker, and PostgreSQL with a separate database per application service.

```mermaid
flowchart LR
  Browser -->|same-origin /api| Nginx[Frontend and API reverse proxy]
  Nginx --> OrderService[Order Service]
  Nginx --> InventoryService[Inventory Service]
  Nginx --> UserService[User Service]
  OrderService --> OrderDB[(orderdb)]
  InventoryService --> InventoryDB[(inventorydb)]
  UserService --> UsersDB[(usersdb)]
  OrderService -->|OrderCreated| Kafka[(Kafka)]
  Kafka --> InventoryService
  InventoryService -->|OrderStatusUpdated| Kafka
  Kafka --> OrderService
  UserService -->|signed access token| Browser
  Browser -->|Bearer token| OrderService
  Browser -->|Bearer token| InventoryService
```

## Service responsibilities

- **Order Service** owns the `orders` table, associates new orders with the authenticated customer UUID, publishes `OrderCreated`, consumes `OrderStatusUpdated`, and returns all orders to admins or only the caller's orders to customers.
- **Inventory Service** owns `products` and processed-order receipts, exposes the catalog and admin analytics, restricts product mutations to ADMIN, consumes `OrderCreated`, and publishes `OrderStatusUpdated`.
- **User Service** owns customer/admin accounts, BCrypt password hashes, registration/login, the authenticated profile endpoint, and 15-minute HS256 access-token issuance.
- **Frontend** calls same-origin `/api/orders`, `/api/products`, `/api/auth`, and `/api/users` paths. Nginx routes those paths to the internal services. Access tokens stay in React memory and are sent in the Authorization header.
- **PostgreSQL** hosts `orderdb`, `inventorydb`, and `usersdb` in separate databases on one PostgreSQL server/volume. A Compose bootstrap service creates `usersdb` idempotently, including when using an already-initialized volume.
- **Kafka** carries `order.created` and `order.status-updated`; each consumer has a dead-letter topic for repeatedly failing messages.

## Authentication and authorization

`POST /api/auth/register` creates only CUSTOMER accounts; administrator accounts are bootstrapped from `ADMIN_USERNAME` and `ADMIN_PASSWORD`. The User Service stores BCrypt hashes and issues 15-minute bearer JWTs. Order and Inventory Services validate tokens locally and authorize CUSTOMER/ADMIN roles without synchronous service calls.

Customers may browse products, create orders, view their own profile, and list/get only their own orders. Admins may view all orders, manage inventory, and access inventory analytics. Order ownership is assigned from the validated JWT subject, never from request data. Existing orders receive a nullable owner column during schema update; unowned legacy orders are accessible only to admins.

JWT signing uses one strong `JWT_SECRET` shared by the three application services. This keeps local validation self-contained, but any service holding the HMAC key can also mint tokens; use asymmetric signing and isolated key distribution for a higher-assurance production deployment. Tokens are held only in browser memory, so a page reload requires signing in again. There is no refresh-token flow.

## Order lifecycle

1. An authenticated CUSTOMER submits `POST /api/orders`. Order Service associates the authenticated UUID, persists `PENDING`, and publishes the unchanged `OrderCreated` event keyed by order ID. The API waits up to ten seconds for broker acknowledgement.
2. Inventory locks the product row in a transaction, checks availability, adjusts stock only when enough units are available, and saves a processed-order receipt keyed by order ID.
3. Inventory publishes `OrderStatusUpdated` with `CONFIRMED` or `REJECTED`. A redelivery finds the receipt and returns its previous result without reserving stock again.
4. Order Service updates persisted status. The dashboard polls APIs to refresh order and inventory state.

The inventory decision is transactional with the receipt. Status publication happens after the reservation transaction; if publishing fails, Kafka retries the consumed event and the receipt allows the service to publish the same decision without repeating the stock deduction.

## Reliability limitations

- Order persistence and Kafka publication are not protected by a transactional outbox. If broker send fails after persistence, the API reports `503` but the order remains `PENDING`; it requires operational recovery.
- The Compose Kafka broker is a single-node development/small deployment configuration, not highly available.
- Compose containers use `restart: unless-stopped`; Java service containers run as a non-root UID.
- Hibernate `ddl-auto: update` is enabled. Use versioned migrations and a reviewed migration plan before production upgrades.
- Nonnegative stock and positive order quantities are enforced in the application, not with PostgreSQL `CHECK` constraints; direct SQL writes can bypass them.
- The current deployment expects TLS termination and backups to be provided externally.
