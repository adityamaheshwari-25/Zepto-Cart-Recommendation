package com.example.cart;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CartRecommenderTest {
    @Test
    void gapChangesTheWinnerAndRecentlyPurchasedRiceIsSuppressed() {
        var items = List.of(
                new CartRecommender.Candidate("sauce", "Sauce", "pantry", 13500, 1, 0, false, 0.9, 0.8, 14, 14),
                new CartRecommender.Candidate("yoghurt", "Yoghurt", "dairy", 6000, 0, 1, false, 0.5, 0.5, 7, 7),
                new CartRecommender.Candidate("rice", "Rice", "pantry", 41200, 1, 1, false, 1, 1, 1, 30));
        assertThat(CartRecommender.rank(items, 5900, 3)).extracting(CartRecommender.Suggestion::sku)
                .containsExactly("yoghurt", "sauce");
        var shelf = CartRecommender.rank(items, 41200, 3);
        assertThat(shelf).extracting(CartRecommender.Suggestion::sku).containsExactly("sauce", "yoghurt");
        assertThat(shelf.getFirst().remainingPaise()).isEqualTo(27700);
    }

    @Test
    void equalScoresHaveStableOrderingAndAtMostTwoSlotsPerCategory() {
        var items = List.of("d", "c", "b", "a").stream().map(sku -> new CartRecommender.Candidate(
                sku, sku, sku.equals("d") ? "bakery" : "dairy", 5000, 1, 0, false, 0, 0, 0, 0)).toList();
        assertThat(CartRecommender.rank(items, 5000, 4)).extracting(CartRecommender.Suggestion::sku)
                .containsExactly("a", "b", "d");
    }
}
