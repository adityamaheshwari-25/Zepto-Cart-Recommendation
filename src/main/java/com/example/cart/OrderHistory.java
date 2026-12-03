package com.example.cart;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Repository
class OrderHistory {
    private final NamedParameterJdbcTemplate jdbc;
    private final String candidateQuery;

    OrderHistory(NamedParameterJdbcTemplate jdbc) throws IOException {
        this.jdbc = jdbc;
        this.candidateQuery = new ClassPathResource("recommendation-features.sql")
                .getContentAsString(StandardCharsets.UTF_8);
    }

    void saveProduct(String storeId, String sku, StoreApi.Product product) {
        jdbc.update("""
                INSERT INTO store_product (store_id, sku, name, category, price_paise, in_stock, offer_eligible)
                VALUES (:store, :sku, :name, :category, :price, :stock, :eligible)
                ON CONFLICT (store_id, sku) DO UPDATE SET name = excluded.name, category = excluded.category,
                    price_paise = excluded.price_paise, in_stock = excluded.in_stock,
                    offer_eligible = excluded.offer_eligible
                """, Map.of("store", storeId, "sku", sku, "name", product.name(), "category", product.category(),
                "price", product.pricePaise(), "stock", product.inStock(), "eligible", product.offerEligible()));
    }

    @Transactional
    public void saveOrder(String storeId, String orderId, StoreApi.CompletedOrder order, Set<String> skus) {
        var key = Map.of("store", storeId, "order", orderId);
        var parameters = new MapSqlParameterSource(key).addValue("skus", skus)
                .addValue("shopper", order.shopperId()).addValue("completed", order.completedAt());
        var knownSkus = jdbc.queryForObject("""
                SELECT count(*) FROM store_product WHERE store_id = :store AND sku IN (:skus)
                """, parameters, Integer.class);
        if (knownSkus == null || knownSkus != skus.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Register all order SKUs in this store first.");
        }
        // The upsert locks the order row until both its header and replacement lines commit.
        jdbc.update("""
                INSERT INTO completed_order (store_id, order_id, shopper_id, completed_at)
                VALUES (:store, :order, :shopper, :completed)
                ON CONFLICT (store_id, order_id) DO UPDATE SET shopper_id = excluded.shopper_id,
                    completed_at = excluded.completed_at
                """, parameters);
        jdbc.update("DELETE FROM order_item WHERE store_id = :store AND order_id = :order", key);
        var lines = order.items().stream().map(item -> new MapSqlParameterSource(key)
                .addValue("sku", item.sku()).addValue("quantity", item.quantity())
                .addValue("checkout", item.addedAtCheckout())).toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate("""
                INSERT INTO order_item (store_id, order_id, sku, quantity, added_at_checkout)
                VALUES (:store, :order, :sku, :quantity, :checkout)
                """, lines);
    }

    List<CartRecommender.Candidate> candidates(String storeId, String shopperId, Set<String> basket) {
        var parameters = new MapSqlParameterSource("store", storeId).addValue("shopper", shopperId)
                .addValue("basket", new SqlArrayValue("text", basket.toArray()));
        return jdbc.query(candidateQuery, parameters, (row, i) -> new CartRecommender.Candidate(
                row.getString("sku"), row.getString("name"), row.getString("category"), row.getLong("price_paise"),
                row.getDouble("complement"), row.getDouble("top_up"), row.getBoolean("popular_fallback"),
                row.getDouble("category_affinity"), row.getDouble("repeat_affinity"),
                row.getInt("elapsed_days"), row.getDouble("typical_days")));
    }
}
