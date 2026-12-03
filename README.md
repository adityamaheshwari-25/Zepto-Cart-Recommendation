# Cart recommendation API

This Java 21 and Spring Boot service answers a checkout question: **given this shopper, their basket, and the amount they still need to spend to unlock an offer, which item should they add?** PostgreSQL holds each store's catalog and completed orders. Checkout supplies the remaining gap in integer paise (₹1 = 100 paise).

For example, Alex has pasta and milk in the basket. At ₹59 short of an offer, a ₹60 tub of yoghurt they buy weekly clears the threshold. At ₹412 short, tomato sauce moves into first place because Alex regularly buys it with pasta. A ₹412 bag of rice would cover the full gap, but Alex bought rice yesterday and usually buys it every 30 days. You can reproduce all three decisions using the included sample orders.

The design takes inspiration from Zepto's article on cart recommendations. The scoring weights, SQL, and sample data are specific to this implementation. [Read the original Zepto engineering article](https://blog.zepto.com/what-do-you-add-recommending-the-right-next-item-when-intent-is-already-there-7a35a408b175).

## Run locally

You need JDK 21, Maven, and a running Podman engine. The commands below work in PowerShell from the project root. On Windows, start your Podman machine with `podman machine start` if it is stopped. On a first installation, create the machine with `podman machine init` before starting it.

**1. Start PostgreSQL.** On first use, create the container and named volume:

```powershell
podman run -d --name cart-recs-postgres -p 127.0.0.1:5447:5432 -v cart-recs-pgdata:/var/lib/postgresql/data -e POSTGRES_DB=cart_recs -e POSTGRES_USER=cart_recs -e POSTGRES_PASSWORD=cart_recs_local docker.io/library/postgres:17
```

If the container already exists and is stopped, run `podman start cart-recs-postgres`. Check that the database reports `accepting connections`:

```powershell
podman exec cart-recs-postgres pg_isready -U cart_recs -d cart_recs
```

**2. Start the API.** Skip this step if the app is already listening on port 8087.

```powershell
mvn spring-boot:run
```

Spring Boot creates the tables on startup and listens on `http://127.0.0.1:8087`. To use another database or port, set `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, or `SERVER_PORT` before starting the app. The default database is `cart_recs` on host port `5447`.

**3. Check the connection.** In a second terminal, send a request that works before any sample data is loaded:

```powershell
Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8087/api/stores/quickstart/recommendations -ContentType application/json -Body '{"shopperId":"alex","basketSkus":[],"gapPaise":0}' | ConvertTo-Json
```

Expect HTTP 200 and `{"gapPaise":0,"recommendations":[]}`. To stop a foreground app, press Ctrl+C. Use `podman stop cart-recs-postgres` to stop the database. Its named volume keeps the data for the next run.

## Try it in the browser with Swagger UI

With the app running, open [Swagger UI on port 8087](http://127.0.0.1:8087/swagger-ui/index.html). Each operation has a **Try it out** button, editable parameters, and an **Examples** dropdown for the JSON body. The app also publishes its [OpenAPI JSON](http://127.0.0.1:8087/v3/api-docs).

Use the same `storeId` for all three operations. The default `swagger-demo` lets you run the following walkthrough from an empty store.

1. **Register or update a product.** Click **Try it out**. Select **Pasta**, enter `pasta` for the `sku` path parameter, and click **Execute**. Repeat with **Tomato sauce** (`sauce`) and **Plain yoghurt** (`yoghurt`). The example selector changes the body. Set the path parameter for each product. Expect HTTP 204 for each write.
2. **Record a completed order.** Execute **First purchase** with `orderId=swagger-order-1`, then **Second purchase** with `orderId=swagger-order-2`. These are Alex's two pasta-and-sauce orders, dated 14 and 7 days before app startup. The second includes yoghurt added at checkout. Reusing an order ID replaces its contents.
3. **Recommend items for a cart gap.** Keep Alex and the pasta basket fixed. Select a gap and click **Execute**. At **₹59**, yoghurt leads and clears the gap. At **₹135**, sauce is an exact fit. At **₹412**, sauce leads and leaves ₹277. At **₹0**, the shelf is empty. For a custom gap, edit `gapPaise` in the body before executing.
4. **Check validation.** Change `gapPaise` to `5900.9` and click **Execute**. Expect HTTP 400 because paise must be whole numbers. Set it back to `5900` and confirm HTTP 200. The first item's `sku` should be `yoghurt` and its `remainingPaise` should be `0`.

If you already ran the Postman collection, you can go straight to the recommendations operation and set `storeId` to `postman-demo` to use its order history.

## Test it with Postman

1. Open Postman Desktop, choose **Import**, and select [CartRecommendations.postman_collection.json](examples/CartRecommendations.postman_collection.json).
2. Open the collection's **Variables** tab. The defaults are `baseUrl=http://127.0.0.1:8087` and `storeId=postman-demo`. Use a dedicated store ID so the fixture assertions reflect only the sample orders. The collection includes its own variables.
3. Choose **Run collection** and run all folders once in their saved order. **Products** registers six SKUs. **Completed orders** records nine purchases with timestamps relative to today. **Recommendations** checks the ranked results. **Validation** checks that a negative gap returns HTTP 400. Each write should return HTTP 204 with an empty body. [Postman's Collection Runner guide](https://learning.postman.com/docs/collections/running-collections/intro-to-collection-runs/)
4. Open **Recommendations → Try your own gap**. Set the collection variable `gapPaise` to an amount such as `8000` for ₹80, then click **Send**. Edit `shopperId` or the request's `basketSkus` to try a different shopper or basket. The other requests keep their fixed examples for comparison.

| Gap | What to expect with Alex's sample basket |
| --- | --- |
| ₹59 (`5900`) | Plain yoghurt at ₹60 leads. The remaining gap is zero. |
| ₹135 (`13500`) | Tomato sauce costs exactly ₹135. This request sets `limit` to 1. |
| ₹412 (`41200`) | Tomato sauce leads and leaves ₹277. Recently repurchased rice is omitted. |
| ₹0 | The offer threshold is already met. The shelf is empty. |

To add your own history, duplicate a product request and change both its URL SKU and body. Then duplicate an order request, give it a **new order ID**, and list your registered SKUs. Reusing an order ID replaces that entire order. Rerunning the collection refreshes its nine sample orders without increasing their count. Use a separate store for experiments that change the expected winners.

For a PowerShell-only demo, run `.\examples\seed-demo.ps1`. It populates the separate store `demo` and prints the ₹59 and ₹412 results. If you have Newman installed, run the same Postman checks from a terminal with `newman run examples/CartRecommendations.postman_collection.json`.

## REST API reference

All paths below are relative to `/api/stores/{storeId}`. Send JSON with `Content-Type: application/json`. Store IDs scope product SKUs, order IDs, shopper history, and recommendations.

### Register or update a product

`PUT /products/{sku}` saves the current store catalog entry and returns **204 No Content**. All five fields are required. Use a positive unit price in paise and nonblank name and category. Changes to stock, price, or offer eligibility apply on the next recommendation request.

```json
{"name":"Plain yoghurt","category":"Dairy","pricePaise":6000,"inStock":true,"offerEligible":true}
```

### Record or replace a completed order

`PUT /orders/{orderId}` returns **204 No Content**. Supply a nonblank shopper ID, a past or present ISO 8601 timestamp with an offset, and 1–500 distinct store SKUs. Each quantity must be a positive integer. Every referenced product must already exist in that store. A repeat PUT replaces the header and items in one transaction.

```json
{
  "shopperId": "alex",
  "completedAt": "2026-12-01T12:00:00Z",
  "items": [
    {"sku":"milk","quantity":1},
    {"sku":"yoghurt","quantity":2,"addedAtCheckout":true}
  ]
}
```

Use the actual completion time when sending your own orders. The optional `addedAtCheckout` flag defaults to false. Two units purchased together count as one order for co-purchase and repeat-purchase signals.

### Get recommendations

`POST /recommendations` returns **200 OK**. Supply a nonblank shopper ID, up to 500 basket SKUs (an empty array is valid), and a nonnegative `gapPaise`. The optional `limit` accepts 1–50 and defaults to 5.

```json
{"shopperId":"alex","basketSkus":["pasta","milk"],"gapPaise":13500,"limit":1}
```

Example response with the sample history:

```json
{
  "gapPaise": 13500,
  "recommendations": [{
    "sku": "sauce",
    "name": "Tomato sauce",
    "category": "Pantry",
    "pricePaise": 13500,
    "score": 0.9348214285714286,
    "remainingPaise": 0,
    "signals": ["BASKET_COMPLEMENT", "DUE_REPEAT"]
  }]
}
```

`score` determines the display order. `remainingPaise` is the gap after adding **one unit** at its current price. The `signals` field identifies how the item entered the candidate pool. A zero gap or a store with no eligible candidates returns an empty list. Invalid input, including duplicate order SKUs, an unknown SKU in an order, or a negative gap, returns **400 Bad Request**.

## How the recommendations work

1. **Find candidates.** Each request reads the store's last 180 days of completed orders. A `BASKET_COMPLEMENT` must share at least two orders with a basket item. The pair count is divided by the geometric mean of both items' order counts, so widely purchased products need stronger evidence of a pairing.
2. **Account for timing.** For a shopper with purchases of a SKU on at least two distinct UTC dates, calculate the median interval between those dates. Hold the SKU back until 75% of its usual cycle has elapsed. A due repeat can enter the pool as `DUE_REPEAT`.
3. **Find checkout additions.** Up to 20 eligible products can enter as `CHECKOUT_TOP_UP` based on how often they were added at checkout. When the available products have no recorded checkout additions, order frequency supplies a `STORE_POPULAR` fallback. New shoppers can receive store-level suggestions and basket complements.
4. **Rank and filter.** At gaps up to ₹60, price fit has 70% of the ranking weight. That weight declines to 20% at ₹300 and above. The remaining weight combines cart relevance and shopper affinity. Only in-stock, offer-eligible items outside the basket can appear, with up to two items per category.

The final score is `priceWeight × priceFit + (1 − priceWeight) × (relevance + personalFit) / 2`. Between ₹60 and ₹300, the price weight decreases linearly. An exact fit scores 1 for price. Below the gap, price fit is `0.75 × price / gap`. Above the gap, it decays as `exp(1 − price / gap)`. Relevance takes the stronger of the basket pairing and the personalized checkout-addition signal. Personal fit takes the stronger of the shopper's repeat-purchase and category affinities. The service orders equal scores by SKU before applying the category cap.

The service computes features in SQL on each request, so newly committed orders affect the next read. The checkout system owns the offer threshold and supplies the gap. The ranker assumes one unit contributes its full catalog price toward that gap.

| Where to look | Responsibility |
| --- | --- |
| [StoreApi.java](src/main/java/com/example/cart/StoreApi.java) | HTTP routes, request validation, and response fields |
| [OrderHistory.java](src/main/java/com/example/cart/OrderHistory.java) and [schema.sql](src/main/resources/schema.sql) | Store catalog, transactional order ingestion, and database schema |
| [recommendation-features.sql](src/main/resources/recommendation-features.sql) | Store-level co-purchases, repeat intervals, category affinity, and top-up candidates |
| [CartRecommender.java](src/main/java/com/example/cart/CartRecommender.java) | Price fit, final score, replenishment filter, and shelf diversity |

## Run the automated tests

1. From the project root, run the ranking tests with `mvn test`. These use in-memory candidate lists.
2. Start the local PostgreSQL container and run `podman exec cart-recs-postgres pg_isready -U cart_recs -d cart_recs`. Wait for `accepting connections`.
3. Run the full suite with the command below. Maven runs the ranking tests during the test phase and the REST/database tests during integration testing. The latter start their own Spring context, use isolated store IDs, and roll back their data.

```powershell
mvn verify
```

Look for `BUILD SUCCESS` and zero failures and errors in both test summaries. Per-suite reports are in `target/surefire-reports` (ranking) and `target/failsafe-reports` (integration). On Windows, if packaging reports a locked JAR, stop the app instance launched from that JAR, rerun `mvn verify`, then restart the app with `mvn spring-boot:run`.

The integration tests cover order retries and corrections, store isolation, stock and offer filtering, the history window, Swagger examples, and invalid inputs including fractional prices, quantities, and gaps. The Postman collection exercises the running HTTP service and leaves its sample store available for experimentation.

## Ways to extend the project

| Goal | Where to start | How to evaluate it |
| --- | --- | --- |
| Lower latency as history grows | Measure the feature query, then precompute store-level pair counts and checkout top-ups. Keep stock and price checks live. | Compare p95 response time and the age of features after a new order. |
| Support real promotions and multi-unit offers | Have checkout supply each SKU's eligible spend contribution. Use it to calculate price fit and the gap after adding the suggested quantity. | For discounted, excluded, and multi-unit items, compare the predicted gap with checkout's actual gap. |
| Learn better ranking weights | Log shelf impressions, item positions, additions, and completed orders. Evaluate new weights on later sessions, then A/B test by gap size. | Track offer-qualified checkouts per eligible cart and overall checkout completion. |
| Serve multiple store operators | Authenticate API callers and authorize catalog updates, order writes, and shopper-history access by store. | Test that a caller authorized for one store cannot write or request recommendations for another. |
