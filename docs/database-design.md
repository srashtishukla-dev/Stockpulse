# Database design

One PostgreSQL server hosts three databases with separate service ownership:

| Database | Owner | Tables |
|---|---|---|
| `orderdb` | Order Service | `orders` |
| `inventorydb` | Inventory Service | `products`, `processed_orders` |
| `usersdb` | User Service | `user_accounts` |

`infrastructure/postgres/init/01-databases.sql` creates `inventorydb` and `usersdb` on first initialization; the image creates `orderdb` from `POSTGRES_DB`. PostgreSQL init scripts do not run again for an already-initialized volume. The idempotent Compose `user-db-init` service ensures `usersdb` exists without deleting or reinitializing existing databases.

## Tables

### `orders`

Owned by Order Service. Stores a generated UUID primary key, nullable `customer_id` UUID, product UUID, positive requested quantity, status (`PENDING`, `CONFIRMED`, or `REJECTED`), creation time, and update time. Product and customer IDs are scalar references; there are no cross-database foreign keys. New orders require an authenticated CUSTOMER and take `customer_id` from the JWT subject. Existing rows acquire a nullable owner column and remain accessible only to admins. An index on `(customer_id, created_at, id)` supports customer history filtering and its stable newest-first ordering.

### `products`

Owned by Inventory Service. Stores generated UUID, unique SKU (up to 80 characters), name (up to 160), category (up to 100), price (`numeric(12,2)`), nonnegative quantity on hand, and creation time. Hibernate updates the schema to add/maintain mapped columns. Existing data is retained; the application does not truncate or reset tables.

### `processed_orders`

Owned by Inventory Service. Uses the order UUID as the receipt key and stores product UUID, quantity, and decision status. The key makes one order receipt unique and supports idempotent event retries. It does not create a cross-service foreign key.

### `user_accounts`

Owned by User Service. Stores generated UUID, optional administrator username, optional customer email, display name, BCrypt password hash, and `CUSTOMER`/`ADMIN` role. Customer registration creates only CUSTOMER accounts. The configured administrator is inserted/updated from `ADMIN_USERNAME` and `ADMIN_PASSWORD`; plaintext passwords are not persisted.

## Seeding and integrity

At startup, Inventory Service inserts the eight catalog examples only when `products` is empty. Restarting with existing products does not insert them again. Prices, SKU uniqueness, nonblank fields, and nonnegative stock are validated in the application; the product row lock serializes reservations and database uniqueness protects SKUs/receipt IDs. The current schema does not declare SQL `CHECK` constraints for nonnegative stock or positive order quantities, so direct SQL writes can bypass those application checks.

## Schema management and operations

`spring.jpa.hibernate.ddl-auto=update` is currently configured. This is convenient for local development and compatible with the existing schema, but is not a reviewed migration process. Production deployments should move to versioned migrations only after preparing and testing a non-destructive migration plan against a database copy. Back up `postgres_data` before upgrades; never remove the volume to apply schema changes.
