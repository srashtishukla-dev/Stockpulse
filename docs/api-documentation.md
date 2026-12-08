# API documentation

All APIs use JSON except `204 No Content` responses. UUIDs identify users, orders, and products. Through the dashboard, requests use same-origin `/api` paths; direct local service ports are User `8083`, Order `8081`, and Inventory `8082`.

Protected requests use `Authorization: Bearer <accessToken>`. Access tokens are HS256 JWTs issued for 15 minutes. Registration accepts only CUSTOMER accounts; ADMIN accounts are provisioned from `ADMIN_USERNAME` and `ADMIN_PASSWORD`.

## Authentication and profile

| Method | Path | Access | Success / errors |
|---|---|---|---|
| `POST` | `/api/auth/register` | Public | `201`, CUSTOMER profile and access token; `400` invalid input; `409` duplicate email |
| `POST` | `/api/auth/login` | Public | `200`, profile and access token; `401` generic invalid-credentials response |
| `GET` | `/api/users/me` | CUSTOMER or ADMIN | `200`, authenticated user's profile; `401` missing/invalid token |

Registration payload:

```json
{
  "displayName": "Customer Name",
  "email": "customer@example.com",
  "password": "a-long-unique-password"
}
```

Login payload uses `identifier` for a customer email or configured administrator username:

```json
{
  "identifier": "customer@example.com",
  "password": "a-long-unique-password"
}
```

The response contains `accessToken`, `tokenType`, `expiresAt`, and a `user` object (`id`, `username`, `email`, `displayName`, `role`). Password hashes are never returned.

## Products and inventory

| Method | Path | Access | Success |
|---|---|---|---|
| `GET` | `/api/products` | Public | `200`, products sorted by name |
| `GET` | `/api/products/page` | Public | `200`, filtered product page; `400` invalid page, size, or filter |
| `GET` | `/api/products/{id}` | Public | `200`, or `404` |
| `GET` | `/api/products/admin/session` | ADMIN | `204`; confirms a valid administrator token; `401` unauthenticated, `403` non-admin |
| `GET` | `/api/products/admin/analytics` | ADMIN | `200`, inventory totals and value; `401` unauthenticated, `403` non-admin |
| `POST` | `/api/products` | ADMIN | `201`, created product; `400` invalid fields, `401` unauthenticated, `403` non-admin, `409` duplicate SKU |
| `PUT` | `/api/products/{id}` | ADMIN | `200`, updated product details; `400` invalid fields, `401` unauthenticated, `403` non-admin, `404` missing product, `409` duplicate SKU |
| `PUT` | `/api/products/{id}/stock` | ADMIN | `200`, updated product stock; `400` invalid quantity, `401` unauthenticated, `403` non-admin, `404` missing product |
| `DELETE` | `/api/products/{id}` | ADMIN | `204`; only when stock is zero; `401` unauthenticated, `403` non-admin, `404` missing product, `409` stock is nonzero |

Create a product:

```json
{
  "sku": "AUDIO-042",
  "name": "Studio Headphones",
  "category": "Audio",
  "price": 79.99,
  "quantityOnHand": 12
}
```

Update details with `PUT /api/products/{id}` using `sku`, `name`, `category`, and `price`. Set stock with `PUT /api/products/{id}/stock` and `{"quantityOnHand":15}`. A product response includes `id`, `sku`, `name`, `category`, `price`, `quantityOnHand`, `stockStatus`, and `createdAt`. Stock status is `OUT_OF_STOCK` at zero, `LOW_STOCK` from one through ten units, and `IN_STOCK` above ten. Prices must be non-negative with up to two fractional digits; stock must be a non-negative integer; SKU, name, and category must be nonblank. SKU is unique. Deleting a stocked product returns `409`.

The existing `GET /api/products` response remains an unpaginated array. Use `GET /api/products/page` for catalog browsing. It accepts zero-based `page` (default `0`), `size` (default `20`, maximum `100`), optional `search` (literal, case-insensitive substring match against product name or SKU), optional exact `category` (case-insensitive), and optional `stockStatus` (`IN_STOCK`, `LOW_STOCK`, or `OUT_OF_STOCK`). Negative pages, sizes outside `1`–`100`, search text over 160 characters, categories over 100 characters, and unknown stock statuses return `400`. Results sort by name ascending and then ID ascending for stable page boundaries. The response includes `content`, `page`, `size`, `totalElements`, and `totalPages`.

Example: `GET /api/products/page?page=1&size=20&search=mouse&category=Electronics&stockStatus=LOW_STOCK`

## Orders

| Method | Path | Access | Success |
|---|---|---|---|
| `GET` | `/api/orders` | CUSTOMER or ADMIN | `200`; paginated history, customer gets own orders, admin gets all |
| `GET` | `/api/orders/{id}` | CUSTOMER or ADMIN | `200` for own order/admin, otherwise `404` |
| `POST` | `/api/orders` | CUSTOMER | `201`, initially `PENDING` |

Create an order:

```json
{
  "productId": "8ecfe93c-938b-44c8-833e-a4d249de6ec1",
  "quantity": 2
}
```

The owner UUID comes from the authenticated token and is not accepted from the request. The order response includes `id`, `productId`, `quantity`, `status`, `createdAt`, and `updatedAt`. Quantity must be positive. Creation is asynchronous: poll `GET /api/orders/{id}` until `CONFIRMED` or `REJECTED`. Insufficient inventory is rejected by Inventory Service.

Order history accepts zero-based `page` (default `0`), `size` (default `20`, maximum `100`), and optional `status` (`PENDING`, `CONFIRMED`, or `REJECTED`) query parameters. Negative pages, sizes outside `1`–`100`, and unknown statuses return `400`. Results sort by creation time descending, then ID descending for stable page boundaries. The response includes `content`, `page`, `size`, `totalElements`, `totalPages`, `first`, `last`, and `statusSummary` with `pending`, `confirmed`, and `rejected` counts. These counts cover the customer's entire order history or all orders for an administrator, independent of the selected page and status filter.

Example: `GET /api/orders?page=1&size=20&status=CONFIRMED`

The services use Spring's HTTP error responses for validation, authorization, missing records, conflicts, and broker errors; clients should handle non-2xx responses rather than relying on one custom error JSON schema.

## Health

- `GET http://localhost:8083/actuator/health`
- `GET http://localhost:8081/actuator/health`
- `GET http://localhost:8082/actuator/health`

Readiness probes are enabled at each service's `/actuator/health/readiness` path for container health checks.
