# Architecture

## Overview

Single Spring Boot application serving both web pages and REST APIs.

## Components

- HelloController: home page at /
- ProductController: product pages, add, delete, buy
- BlinkutController: store products, cart reservation, checkout, orders, payment webhook, evaluation setup
- Spring Data JPA: persistence layer
- H2 file database at ./data/shopdb: local storage

## Flow

1. Client fetches products for a store.
2. Client reserves items in the cart.
3. Client checks out to create an order.
4. Payment provider calls the webhook.
5. Webhook signature is verified with HMAC-SHA256 using WEBHOOK_SECRET from the environment.
6. Client reads the order status.

## Configuration

- PORT environment variable controls the listen port, default 8081.
- WEBHOOK_SECRET environment variable holds the webhook secret. It is never committed to Git.
- data/ and .env are gitignored.

## Deployment note

H2 file storage suits a single instance. For multiple instances, move to a managed database such as PostgreSQL.
