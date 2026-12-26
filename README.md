# Shop - Blinkut Backend

Spring Boot backend for a quick-commerce store: store products, cart reservation, checkout, orders, and a signed payment webhook.

## Run locally

```powershell
$env:WEBHOOK_SECRET="your-webhook-secret"
.\mvnw.cmd spring-boot:run
```

## Environment variables

| Name | Purpose |
| --- | --- |
| PORT | Port to listen on. Defaults to 8081 locally |
| WEBHOOK_SECRET | Secret used to verify payment webhook signatures |

## API

| Method | Path | Purpose |
| --- | --- | --- |
| GET | / | Home page |
| GET | /products | Product list page |
| GET | /add | Add product |
| GET | /delete/{id} | Delete product |
| GET | /buy/{id} | Buy product |
| POST | /api/eval/setup | Seed evaluation data |
| GET | /api/stores/{storeId}/products | Products for a store |
| POST | /api/cart/reserve | Reserve items in cart |
| POST | /api/checkout | Place an order |
| GET | /api/orders/{id} | Get order details |
| POST | /api/payments/webhook | Payment webhook, HMAC-SHA256 signed |

## Tech

Java, Spring Boot, Spring Data JPA, H2 file database.

