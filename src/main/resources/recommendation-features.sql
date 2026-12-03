WITH basket AS (
    SELECT unnest(CAST(:basket AS text[])) AS sku
), history AS (
    SELECT o.order_id, o.shopper_id, (o.completed_at AT TIME ZONE 'UTC')::date AS purchase_day,
           i.sku, i.added_at_checkout, p.category
    FROM completed_order o
    JOIN order_item i USING (store_id, order_id)
    JOIN store_product p USING (store_id, sku)
    WHERE o.store_id = :store AND o.completed_at BETWEEN now() - interval '180 days' AND now()
), available AS (
    SELECT * FROM store_product p
    WHERE p.store_id = :store AND p.in_stock AND p.offer_eligible
      AND NOT EXISTS (SELECT 1 FROM basket WHERE sku = p.sku)
), sku_counts AS (
    SELECT sku, count(*) AS orders, count(*) FILTER (WHERE added_at_checkout) AS checkout_adds
    FROM history GROUP BY sku
), pairs AS (
    SELECT anchor.sku AS anchor, other.sku, count(*) AS together
    FROM history anchor
    JOIN basket ON basket.sku = anchor.sku
    JOIN history other ON other.order_id = anchor.order_id AND other.sku <> anchor.sku
    GROUP BY anchor.sku, other.sku HAVING count(*) >= 2
), complements AS (
    SELECT pairs.sku, max(together / sqrt(a.orders::float8 * b.orders)) AS strength
    FROM pairs JOIN sku_counts a ON a.sku = pairs.anchor JOIN sku_counts b ON b.sku = pairs.sku
    GROUP BY pairs.sku
), shopper_history AS (
    SELECT * FROM history WHERE shopper_id = :shopper
), shopper_total AS (
    SELECT count(DISTINCT order_id)::float8 AS orders FROM shopper_history
), categories AS (
    SELECT category, count(DISTINCT order_id) / (SELECT orders FROM shopper_total) AS affinity
    FROM shopper_history GROUP BY category
), purchase_days AS (
    SELECT sku, purchase_day, count(*) AS orders,
           purchase_day - lag(purchase_day) OVER (PARTITION BY sku ORDER BY purchase_day) AS interval_days
    FROM shopper_history GROUP BY sku, purchase_day
), habits AS (
    SELECT sku, sum(orders) / (SELECT orders FROM shopper_total) AS affinity,
           (now() AT TIME ZONE 'UTC')::date - max(purchase_day) AS elapsed_days,
           percentile_cont(0.5) WITHIN GROUP (ORDER BY interval_days) AS typical_days
    FROM purchase_days GROUP BY sku HAVING count(*) >= 2
), top_up_counts AS (
    SELECT sku, orders, checkout_adds, max(checkout_adds) OVER () = 0 AS popular_fallback
    FROM sku_counts JOIN available USING (sku)
), top_up_pool AS (
    SELECT sku, popular_fallback, CASE WHEN popular_fallback THEN orders ELSE checkout_adds END AS hits
    FROM top_up_counts
), top_ups AS (
    SELECT sku, popular_fallback, hits::float8 / max(hits) OVER () AS strength
    FROM top_up_pool WHERE hits > 0 ORDER BY hits DESC, sku LIMIT 20
)
SELECT p.sku, p.name, p.category, p.price_paise, coalesce(c.strength, 0) AS complement,
       coalesce(t.strength, 0) AS top_up, coalesce(t.popular_fallback, false) AS popular_fallback,
       coalesce(cat.affinity, 0) AS category_affinity, coalesce(h.affinity, 0) AS repeat_affinity,
       coalesce(h.elapsed_days, 0) AS elapsed_days, coalesce(h.typical_days, 0) AS typical_days
FROM available p
LEFT JOIN complements c ON c.sku = p.sku
LEFT JOIN habits h ON h.sku = p.sku
LEFT JOIN top_ups t ON t.sku = p.sku
LEFT JOIN categories cat ON cat.category = p.category
WHERE c.sku IS NOT NULL OR h.sku IS NOT NULL OR t.sku IS NOT NULL
