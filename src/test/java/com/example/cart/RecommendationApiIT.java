package com.example.cart;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(useMainMethod = SpringBootTest.UseMainMethod.ALWAYS)
@AutoConfigureMockMvc
@Transactional
class RecommendationApiIT {
    @Autowired MockMvc mvc;
    final String base = "/api/stores/test-" + UUID.randomUUID();

    @Test
    void swaggerPublishesStoreOperationsAndEditableExamples() throws Exception {
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/stores/{storeId}/products/{sku}'].put.requestBody"
                        + ".content['application/json'].examples.Yoghurt.value.pricePaise").value(6000))
                .andExpect(jsonPath("$.paths['/api/stores/{storeId}/orders/{orderId}'].put.requestBody"
                        + ".content['application/json'].examples['Second purchase']['$ref']")
                        .value("#/components/examples/SecondPurchase"))
                .andExpect(jsonPath("$.components.examples.SecondPurchase.value.items[2].sku").value("yoghurt"))
                .andExpect(jsonPath("$.paths['/api/stores/{storeId}/recommendations'].post.requestBody"
                        + ".content['application/json'].examples['Large gap'].value.gapPaise").value(41200));
    }

    @Test
    void replayDoesNotInflatePairSupportAndCorrectionsChangeTheNextRead() throws Exception {
        product("pasta", true, true);
        product("sauce", true, true);
        order("one", 14, "pasta", "sauce");
        order("one", 14, "pasta", "sauce");
        recommend("new", "[\"pasta\"]", 5000)
                .andExpect(jsonPath("$.recommendations[0].signals[0]").value("STORE_POPULAR"))
                .andExpect(jsonPath("$.recommendations[0].signals.length()").value(1));
        order("two", 7, "pasta", "sauce");
        recommend("alex", "[\"pasta\"]", 5000)
                .andExpect(jsonPath("$.recommendations[0].sku").value("sauce"))
                .andExpect(jsonPath("$.recommendations[0].signals[0]").value("BASKET_COMPLEMENT"))
                .andExpect(jsonPath("$.recommendations[0].signals[1]").value("DUE_REPEAT"));
        order("two", 7, "pasta");
        recommend("alex", "[\"pasta\"]", 5000)
                .andExpect(jsonPath("$.recommendations[0].signals.length()").value(1));
    }

    @Test
    void onlyEligibleCurrentStoreHistoryReachesTheShelf() throws Exception {
        product("milk", true, true);
        product("bread", false, true);
        product("rice", true, false);
        product("old", true, true);
        order("recent", 1, "milk", "bread", "rice");
        order("expired", 181, "old");
        recommend("new", "[]", 5000).andExpect(jsonPath("$.recommendations.length()").value(1))
                .andExpect(jsonPath("$.recommendations[0].sku").value("milk"));
        recommend("new", "[\"milk\"]", 5000).andExpect(jsonPath("$.recommendations").isEmpty());
        recommend("new", "[]", 0).andExpect(jsonPath("$.recommendations").isEmpty());
        mvc.perform(post(base + "-other/recommendations").contentType("application/json")
                .content("{\"shopperId\":\"alex\",\"basketSkus\":[],\"gapPaise\":100}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.recommendations").isEmpty());
    }

    @Test
    void rejectsBadCartsAndUnknownOrderProducts() throws Exception {
        mvc.perform(post(base + "/recommendations").contentType("application/json")
                .content("{\"shopperId\":\"alex\",\"basketSkus\":[],\"gapPaise\":-1}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(base + "/orders/o1").contentType("application/json")
                .content("{\"shopperId\":\"alex\",\"completedAt\":\"2024-01-01T00:00:00Z\","
                        + "\"items\":[{\"sku\":\"unknown\",\"quantity\":1}]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsFractionalMoneyAndQuantities() throws Exception {
        mvc.perform(post(base + "/recommendations").contentType("application/json").content("""
                {"shopperId":"alex","basketSkus":[],"gapPaise":5900.9}
                """)).andExpect(status().isBadRequest());

        mvc.perform(put(base + "/products/milk").contentType("application/json").content("""
                {"name":"Milk","category":"dairy","pricePaise":5000.9,"inStock":true,"offerEligible":true}
                """)).andExpect(status().isBadRequest());

        product("milk", true, true);
        mvc.perform(put(base + "/orders/one").contentType("application/json").content("""
                {"shopperId":"alex","completedAt":"%s","items":[{"sku":"milk","quantity":1.5}]}
                """.formatted(Instant.now().minus(1, ChronoUnit.DAYS)))).andExpect(status().isBadRequest());
        recommend("alex", "[]", 5000).andExpect(jsonPath("$.recommendations").isEmpty());
    }

    private void product(String sku, boolean stock, boolean eligible) throws Exception {
        mvc.perform(put(base + "/products/" + sku).contentType("application/json").content("""
                {"name":"%s","category":"pantry","pricePaise":5000,"inStock":%s,"offerEligible":%s}
                """.formatted(sku, stock, eligible))).andExpect(status().isNoContent());
    }

    private void order(String id, int daysAgo, String... skus) throws Exception {
        String items = java.util.Arrays.stream(skus).map(sku -> "{\"sku\":\"" + sku + "\",\"quantity\":1}")
                .collect(java.util.stream.Collectors.joining(","));
        mvc.perform(put(base + "/orders/" + id).contentType("application/json").content("""
                {"shopperId":"alex","completedAt":"%s","items":[%s]}
                """.formatted(Instant.now().minus(daysAgo, ChronoUnit.DAYS), items))).andExpect(status().isNoContent());
    }

    private ResultActions recommend(String shopper, String basket, long gap) throws Exception {
        return mvc.perform(post(base + "/recommendations").contentType("application/json").content("""
                {"shopperId":"%s","basketSkus":%s,"gapPaise":%d}
                """.formatted(shopper, basket, gap))).andExpect(status().isOk());
    }
}
