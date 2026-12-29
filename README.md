# ShopStream

[![CI](https://github.com/vs-29/ShopStream/actions/workflows/ci.yml/badge.svg)](https://github.com/vs-29/ShopStream/actions/workflows/ci.yml)

ShopStream is the backend of a quick-commerce shop, with a small live web page. Four Spring Boot services take an order, reserve its stock, collect the payment and deliver it. They never call each other: they talk through Kafka events.

The project focuses on what goes wrong in a system like this: two customers want the last item, a message arrives twice, Kafka is down, or the payment gateway never answers.

**Built with:** Java 21, Spring Boot 4.2, Spring Security (JWT), Hibernate/JPA, Flyway, Kafka, PostgreSQL, Redis, Resilience4j, React, TypeScript, Docker, Testcontainers, GitHub Actions

**Jump to:** [Architecture](#architecture) · [Design decisions](#design-decisions) · [Challenges](#challenges) · [Run it](#run-it) · [API](#api) · [Known limits](#known-limits)

## Features in Release 1

- **Accounts:** customers sign up and log in. There are three roles: customer, admin and rider.
- **Catalogue:** search, filter, sort and page through products. Admins add, edit and hide them.
- **Cart:** a customer collects several items and places them as one order. Items that are out of stock cannot be added.
- **Stock:** admins adjust stock and list what is running low.
- **Orders:** placing an order is safe to repeat, so a double tap creates one order.
- **Stock reservation:** an order gets all of its items or none, and stock is never oversold.
- **Payment:** a simulated gateway that can decline, answer slowly or be down.
- **Time limit:** an order that is not paid within 2 minutes is cancelled, its stock goes back, and so does any money that was taken.
- **Finding a rider:** every order is offered to the rider who has been free the longest. They have 15 seconds to accept, then the next rider is asked.
- **Delivery:** the rider picks up the packed order, and can finish only with the 4-digit code that the customer sees.
- **Live orders page:** customers watch their own orders change, and admins see everyone's newest orders.
- **Docker:** one command starts the whole shop.

## Architecture

```mermaid
flowchart TB
    page["Web page<br/>React, served by nginx"]

    order["Order service<br/>accounts, orders, live updates"]
    inventory["Inventory service<br/>catalogue, stock, reservations"]
    payment["Payment service<br/>payments, simulated gateway"]
    delivery["Delivery service<br/>riders, deliveries, live updates"]

    orders_db[("orders_db")]
    inventory_db[("inventory_db")]
    redis[("Redis<br/>categories")]
    payment_db[("payment_db")]
    delivery_db[("delivery_db")]

    kafka{{"Kafka: order.events, inventory.events, payment.events, delivery.events"}}

    page -- "REST and live updates" --> order
    page -- "REST" --> inventory
    page -- "REST and live updates" --> delivery

    order --> orders_db
    inventory --> inventory_db
    inventory --> redis
    payment --> payment_db
    delivery --> delivery_db

    order <-- "events" --> kafka
    inventory <-- "events" --> kafka
    payment <-- "events" --> kafka
    delivery <-- "events" --> kafka
```

Each service owns its database, and no service reads another one's tables. Locally, the four databases share one PostgreSQL server.

| Service | What only this service decides |
| --- | --- |
| Order | Who may log in as a customer or admin, and the status of every order |
| Inventory | What is sold, at what price, and who gets the last item |
| Payment | Whether an order is charged, and whether money goes back |
| Delivery | Which rider gets an order, and whether the delivery code is right |

### Inside a service

All four services are built the same way. Code is grouped by topic first, such as `ordering` or `stock`, and then by layer:

| Package | Job |
| --- | --- |
| `api` | Takes the HTTP request and shapes the answer |
| `application` | Runs one use case in one transaction |
| `domain` | The entities and their rules, such as which status may follow which |
| `infrastructure` | Reads and writes the database |
| `messaging` | One per service: the Kafka listeners, the outbox and the list of handled events |

A message from Kafka takes the same path every time. Steps 2 to 4 are one database transaction, so either all of them happen or none:

1. A listener receives the event.
2. It writes the event's id to `processed_events`, and stops if the id is already there.
3. It calls the application layer, which changes the data.
4. The answer is saved as a new event in the `outbox` table.
5. Shortly after, the relay sends that event to Kafka.

### What happens to an order

```mermaid
sequenceDiagram
    actor C as Customer
    participant O as Order
    participant K as Kafka
    participant I as Inventory
    participant P as Payment

    C->>O: POST /api/orders
    O-->>C: 202 Accepted, status PLACED
    O->>K: OrderPlaced
    K->>I: OrderPlaced
    alt Not enough stock, or the price changed
        I->>K: StockRejected
        K->>O: StockRejected
        O-->>C: live update: CANCELLED
    else Every item is reserved
        I->>K: StockReserved
        K->>P: StockReserved
        alt Payment works
            P->>K: PaymentCompleted
            K->>O: PaymentCompleted
            O-->>C: live update: CONFIRMED
        else Payment fails
            P->>K: PaymentFailed
            K->>O: PaymentFailed
            O-->>C: live update: CANCELLED
            O->>K: OrderCancelled
            K->>I: OrderCancelled
            Note over I: puts the stock back
        else No answer within 2 minutes
            O-->>C: live update: CANCELLED
            O->>K: OrderCancelled
            K->>I: OrderCancelled
            Note over I: puts the stock back
            K->>P: OrderCancelled
            Note over P: gives back any money it took
        end
    end
```

This is a **saga**: no transaction spans the databases. Each service commits its own step, and a later failure is undone by another step, such as putting the stock back.

### From confirmed to delivered

```mermaid
sequenceDiagram
    actor A as Admin
    actor R as Rider
    participant O as Order
    participant K as Kafka
    participant D as Delivery

    O->>K: OrderConfirmed
    K->>D: OrderConfirmed
    Note over D: a delivery without a rider
    A->>O: start packing
    loop until a rider accepts
        D->>R: offer to the longest free rider, for 15 seconds
        R-->>D: accept, reject or no answer
    end
    D->>K: RiderAssigned
    K->>O: RiderAssigned
    A->>O: mark packed
    O->>K: OrderPacked
    K->>D: OrderPacked
    R->>D: picked up
    D->>K: DeliveryPickedUp
    K->>O: DeliveryPickedUp
    Note over R: the customer tells the rider the code
    R->>D: delivered, with the code
    D->>K: DeliveryCompleted
    K->>O: DeliveryCompleted
```

### The status of an order

```mermaid
stateDiagram-v2
    [*] --> PLACED
    PLACED --> CONFIRMED: paid
    PLACED --> CANCELLED: no stock, new price,<br/>payment failed or too late
    CONFIRMED --> PACKING: admin starts packing
    PACKING --> PACKED: admin is done
    PACKED --> OUT_FOR_DELIVERY: rider picks it up
    OUT_FOR_DELIVERY --> DELIVERED: right code
    DELIVERED --> [*]
    CANCELLED --> [*]
```

Only the Order service changes an order's status, and no step can be skipped. The Delivery service reports what the rider did, and the Order service decides what that means for the order. The rider is not a status, because one can be found before, during or after packing.

### Topics and events

| Topic | Events | Read by |
| --- | --- | --- |
| `order.events` | `OrderPlaced` | Inventory |
| | `OrderCancelled` | Inventory, Payment |
| | `OrderConfirmed`, `OrderPacked` | Delivery |
| `inventory.events` | `StockReserved`, `StockRejected` | Order, Payment |
| `payment.events` | `PaymentCompleted`, `PaymentFailed` | Order |
| `delivery.events` | `RiderAssigned`, `DeliveryPickedUp`, `DeliveryCompleted` | Order |

## Design decisions

Each part says what was chosen and why. The biggest ones also name the cost.

### Services talk through events, not calls

If the Order service called Inventory and Payment directly, all three would have to be up for every order. With Kafka between them, a customer can place an order while another service is down or restarting, and that service catches up later.

**The cost:** the customer first sees `PLACED` and gets the real answer a moment later, so the page needs live updates. Every service also has to cope with messages that come late or twice. Most of the decisions below exist because of that.

### No lost events: transactional outbox

Saving an order and sending an event to Kafka are two separate systems, so a crash between them could lose the event. Instead, the event is saved in an `outbox` table in the same transaction as the order. A relay checks that table twice a second and sends what is waiting. If Kafka is down, orders are still accepted and their events wait.

A PostgreSQL advisory lock lets only one copy of a service relay at a time, which keeps events in order.

**The cost:** up to about half a second of extra delay per step, and an event can be sent twice.

### No double work: idempotent consumers

Kafka may deliver an event more than once. Each consumer writes the event's id to a `processed_events` table in the same transaction as its work, so a repeat is skipped. If the work fails, the id is rolled back too, and the retry is not mistaken for a repeat.

The same idea protects the other edges:

- **Placing an order** needs an `Idempotency-Key` header. The same key with the same order returns the first order. The same key with a different order gets a 422.
- **Paying** uses the order id as the gateway's payment key, so a retry after a crash or timeout cannot charge twice.

### No overselling: optimistic locking

Every stock row has a version number. When two orders change the same row at once, the second one fails and tries again with fresh stock, up to three times in total. After that, the event goes back to Kafka's own retry. A database check that stock can never drop below zero is the last safety net.

Optimistic locking suits a shop where most orders touch different products, because nobody waits for a lock. For one very popular product it means more retries.

A test sends 100 orders for the last 10 items and checks that stock is never oversold.

The Delivery service protects riders in the same way: when two admins pick the same free rider at once, only one succeeds.

### Finding a rider: queues in the database, not in memory

Two queues meet: orders without a rider, oldest first, and free riders, longest free first. Both are ordinary PostgreSQL tables, sorted by a time. A Java `PriorityQueue` would be empty after a restart, and two copies of the service would each have a different one.

The 15 seconds are also a time in the database, `expires_at`. A job looks every second for offers that ran out, so a restart loses no timer. A rider who says no or does not answer goes to the back of the queue, and is asked about the same order again after a minute at the earliest. Meanwhile an admin can choose a rider by hand.

A rider can press Accept in the same moment as the offer runs out. Both changes say "only if it is still open", so the database lets exactly one of them win:

```sql
UPDATE offers SET status = 'ACCEPTED'
WHERE id = ? AND rider_id = ? AND status = 'OFFERED' AND expires_at > ?
```

**Why the longest free rider:** all riders wait at one store, so taking turns is fair. With several stores, the distance would matter more. The rule is in one small class, `LongestFreeFirst`, so it can be replaced without touching the rest.

### Events for one order stay in order

The order id is the Kafka message key, so all events about one order on a topic go to the same partition. There are three partitions, and Inventory and Payment read them with three threads each, so each can work on up to three orders at the same moment.

### A payment gateway that cannot be trusted

- Each call has a 2-second timeout and up to three tries.
- A circuit breaker stops calling when at least half of the recent calls failed, and tests the gateway again after 30 seconds.
- No answer does not mean no charge. The order is cancelled, the payment is marked `VOIDING`, and a job keeps asking the gateway to cancel it until that works.

### No order waits forever: a 2-minute limit

If the Payment service is down, nobody answers. So a job in the Order service looks every 5 seconds for orders that are still `PLACED` after 2 minutes, and cancels them. The time counts from the order's `created_at` in the database, so a restart does not reset it. The hard part is an answer that arrives late:

| Late case | What happens |
| --- | --- |
| Payment comes back after the limit | Every order carries a `payBefore` time, so Payment does not charge it |
| The money was already taken | Payment hears `OrderCancelled` and gives it back |
| The cancel arrives during a charge | Both write a row with the same unique `order_id`, so only one is saved. Either way, the money goes back |
| Payment crashed right after a charge | It has no record of the charge, so it asks the gateway to cancel the order's payment key anyway |
| "Paid" and the time limit meet | The order's version number lets only one of them change the order |
| Inventory comes back after the limit | It reads `OrderPlaced` and then `OrderCancelled`, in that order, so the stock is reserved and put back |

**The cost:** if the Order service itself is down for longer than 2 minutes, a paid order can be cancelled and refunded. To make that rare, the job waits a minute after a start, so waiting payments are read first.

### Cache only what is safe to be stale

Redis holds only the category list, for 10 minutes. Prices and stock always come from PostgreSQL, because an old price or stock count would mislead a customer. If Redis is down, the service reads from the database instead.

The order also carries the price the customer saw. If the price has changed since, the order is rejected with `PRICE_CHANGED` and nothing is charged.

### Live updates: Server-Sent Events

Updates only flow from the server to the browser, so SSE is enough and simpler than WebSockets. Messages can arrive out of order, so each one carries the order's version and the page ignores older ones. When the connection drops, the page reconnects and loads the orders again.

### Security

- Customers and admins log in at the Order service and get a JWT that is valid for 60 minutes. Every service checks it by itself.
- Riders log in at the Delivery service with a phone number and a PIN. Their JWT lasts 12 hours, so nobody is logged out in the middle of a shift.
- Passwords and PINs are hashed with BCrypt. Sign-up can only create customers.
- The customer id always comes from the token, never from the request body.
- Secrets come from the environment. Containers run as a non-root user.

### Delivery code: only a hash leaves the Order service

The Order service makes a random 4-digit code when the order is confirmed, and shows it to the customer while the rider is on the way. The Delivery service gets only a BCrypt hash, so it can check a code but cannot read it. The plain code never travels through Kafka, and no admin or rider page shows it.

Four digits are easy to guess if you may try often, and a hash alone does not change that. So after five wrong codes the handover is locked until an admin allows more tries.

### When something fails

| Failure | What happens |
| --- | --- |
| Kafka is down | Orders are accepted, and events wait in the outbox. After 2 minutes the orders are cancelled |
| Redis is down | Categories come from PostgreSQL |
| A service is down | Its events wait in Kafka until it is back. An order that is not paid within 2 minutes is cancelled |
| A message keeps failing | It is tried four times, then moved to a dead-letter topic (`*.DLT`) |
| The gateway is down or too slow | The order is cancelled, the stock goes back, and any charge is cancelled later |
| The live connection drops | The page reconnects and catches up |

To follow one order through the logs of all the services, search for its correlation id. The Order service returns it in the `X-Correlation-Id` header.

## Challenges

These problems came up while planning, building and trying out the shop.

### A confirmed order that no rider could get

**What happened:** order 1006 was paid and confirmed, but the Delivery service said it did not know the order. The outbox had marked the `OrderConfirmed` event as sent, yet the event was not in Kafka.

**Why:** two things had gone wrong together. An older copy of the services was still running next to the containers, on the same database and Kafka. And the Kafka container had been recreated without a volume, so it had forgotten everything. Kafka numbers its senders to recognise repeated messages, and an empty Kafka starts again at 0. In a separate test Kafka, two senders did end up with the same number. The most likely explanation is that Kafka took the real event for a repeat and dropped it, but that last step was not proven for order 1006 itself.

**The fix:** Kafka now keeps its data in a volume, and only one copy of the shop may run at a time.

**The lesson:** an outbox only promises that an event is handed to Kafka. It is as safe as the Kafka behind it.

### Customers could order what was not there

**What happened:** the first version of the page did not know the stock. It accepted an order for an item with 0 left, and the order was cancelled a moment later. The data was correct, but it was a bad experience.

**The fix:** the page now shows how many are left, blocks items that are out of stock, and checks the cart again right before ordering.

**The lesson:** the check on the page is only there to help the customer. Two people can still see the same last item, so Inventory always makes the real decision.

### Orders that waited forever

**What happened:** with the Payment service down, an order stayed `PLACED` and its stock stayed reserved. If Payment came back hours later, it could still charge the customer.

**The fix:** the [2-minute limit](#no-order-waits-forever-a-2-minute-limit). Cancelling the order was the easy part. Most of the work was the late answers, where a payment and a cancel cross each other.

**The lesson:** in a system built on events, "no answer" is a case of its own and needs a rule.

### One price on the page, another at checkout

**What happened:** the first plan was to cache the product list in Redis and read the real price only at checkout. A customer could then see one price and be charged another.

**The fix:** the product cache was dropped before it was built. Prices come from PostgreSQL, and each order carries the price the customer saw, so a changed price stops the order before any payment.

**The lesson:** before caching something, ask what happens when it is a little old. An old category name does no harm, but an old price does.

### A cache that could take the page down

**What happened:** with Redis stopped, a cached list answered with an error 500, although PostgreSQL had the data.

**The fix:** Redis gets half a second to answer. If it fails, the service logs the problem and reads from PostgreSQL.

### A 4-digit code is easy to guess

**What happened:** hashing the delivery code hides it from the Delivery service, but there are only 10,000 codes to try. So wrong codes are counted, and five of them lock the handover.

**The catch:** a wrong code throws an exception, and an exception normally undoes the whole transaction. That would undo the count as well, and a rider could guess forever. This one exception is therefore told not to roll back.

### Keeping a live connection honest

- **Login:** the browser's own `EventSource` cannot send a login token in a header. The page reads the stream with `fetch` instead, and reconnects by itself.
- **Dead connections:** a connection can break without anyone noticing. The server says "still here" every 10 seconds, and the page reconnects after 25 seconds of silence.
- **Stopping:** open live connections made the Order service take 30 seconds to stop. It now hangs up first, and the pages call back.

## Run it

You need Docker. Copy the example settings and fill in `JWT_SECRET` (at least 32 characters), `ADMIN_EMAIL` and `ADMIN_PASSWORD`:

```shell
cp .env.example .env
```

Start everything. The first build takes a few minutes:

```shell
docker compose --profile shop up -d --build
```

A new shop is empty. Open http://localhost:8080, log in with your `ADMIN_EMAIL` and `ADMIN_PASSWORD`, and add the first items under **Store**.

Then log out, sign up as a customer, fill the cart and place an order. The API and the database store prices in paise, so 6000 is ₹60.

Stop it and keep the data:

```shell
docker compose --profile shop stop
```

To see orders fail, set `GATEWAY_DECLINE_PERCENT=100` or `GATEWAY_DOWN=true` in `.env` and run the start command again.

### For development

This needs Java 21 and Node 22. Start only PostgreSQL, Redis and Kafka, then run each service and the page in its own terminal. Never run both versions of the shop at once: they share the same database and Kafka, so old code could handle new orders.

```shell
docker compose up -d
./mvnw install -DskipTests
./mvnw -pl order-service spring-boot:run
./mvnw -pl inventory-service spring-boot:run
./mvnw -pl payment-service spring-boot:run
./mvnw -pl delivery-service spring-boot:run
```

```shell
cd web
npm ci
npm run dev
```

The page is then on http://localhost:5173. On Windows, use `.\mvnw.cmd` instead of `./mvnw`.

## API

| Service | Endpoint | Who |
| --- | --- | --- |
| Order, 8081 | `POST /api/auth/signup`, `POST /api/auth/login` | Anyone |
| | `POST /api/orders`, `GET /api/orders/mine` | Customer |
| | `GET /api/orders/{id}` | The order's customer, admin |
| | `GET /api/orders/stream` (live updates) | Customer, admin |
| | `GET /api/orders` (the 50 newest) | Admin |
| | `POST /api/orders/{id}/packing`, `POST /api/orders/{id}/packed` | Admin |
| Inventory, 8082 | `GET /api/categories`, `GET /api/products` | Anyone |
| | `POST /api/products`, `PUT /api/products/{id}`, `POST /api/products/{id}/hide` | Admin |
| | `GET /api/stock`, `GET /api/stock/low`, `POST /api/stock/adjust` | Admin |
| Payment, 8083 | `GET /api/payments/{orderId}` | Admin |
| Delivery, 8084 | `POST /api/rider/login` | Anyone |
| | `GET /api/rider/me`, `POST /api/rider/online`, `POST /api/rider/offline` | Rider |
| | `GET /api/rider/stream` (live updates) | Rider |
| | `POST /api/rider/offers/{offerId}/accept`, `POST /api/rider/offers/{offerId}/reject` | Rider |
| | `POST /api/rider/deliveries/{orderId}/picked-up`, `POST /api/rider/deliveries/{orderId}/delivered` | Rider |
| | `GET /api/riders`, `POST /api/riders`, `POST /api/riders/{id}/deactivate` | Admin |
| | `GET /api/deliveries/waiting` | Admin |
| | `POST /api/deliveries/{orderId}/assign`, `POST /api/deliveries/{orderId}/unlock` | Admin |

These ports are open when you run the services yourself. In the Docker version, only the page's port 8080 is open, and it passes on the calls that the page needs. Errors use the Problem Details format (RFC 9457).

## Tests

```shell
./mvnw verify
```

The tests start real PostgreSQL and Kafka containers with Testcontainers, so Docker must be running. They cover the hard cases: 100 orders for the last 10 items, the same tap ten times at once, a rider who accepts just as the offer runs out, repeated events, a gateway that answers too late, a cancel in the middle of a charge, and stock that is put back exactly once.

GitHub Actions runs the tests on every pull request and checks that all images build. On `main`, it also publishes the images to GitHub's container registry.

## Project structure

| Folder | What is in it |
| --- | --- |
| `order-service`, `inventory-service`, `payment-service`, `delivery-service` | The four services, each with its own Flyway migrations |
| `shopstream-events` | The event classes and topic names that the services share |
| `web` | The React page and its nginx settings |
| `infra` | The script that creates the databases |

## Known limits

- The shop has not been load tested, so there are no numbers yet for how many orders it can handle.
- The simulated gateway keeps its payments in memory, so after a restart of the Payment service it no longer knows what it charged.
- Each copy of the Order and Delivery services only updates the browsers connected to it, so live updates need one copy for now.
- A rider who closes the page without going offline stays in the queue, so an order can lose 15 seconds on them.
- A rider cannot be swapped after being assigned, and wrong PIN tries at the rider's login are not limited.
- Kafka runs as a single broker, which is fine for a laptop but not for production. If its data is lost, so are the events that were not read yet.
- The product list shows the stock of the moment it was read. If two customers want the last item, one order is still cancelled.

## What is next

- **Planned:** a full customer app, several stores, a live map and ratings.

## License

[MIT](LICENSE)
