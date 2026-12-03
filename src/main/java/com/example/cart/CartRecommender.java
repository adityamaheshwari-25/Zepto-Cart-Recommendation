package com.example.cart;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

final class CartRecommender {
    private static final long SMALL_GAP_PAISE = 6_000;
    private static final long LARGE_GAP_PAISE = 30_000;
    private static final double SMALL_GAP_PRICE_WEIGHT = 0.70;
    private static final double LARGE_GAP_PRICE_WEIGHT = 0.20;
    private static final double MIN_REPURCHASE_CYCLE = 0.75;
    private static final int MAX_ITEMS_PER_CATEGORY = 2;

    record Candidate(String sku, String name, String category, long pricePaise,
                     double complement, double topUp, boolean popularFallback, double categoryAffinity,
                     double repeatAffinity, int elapsedDays, double typicalDays) {}

    record Suggestion(String sku, String name, String category, long pricePaise, double score,
                      long remainingPaise, List<String> signals) {}

    static List<Suggestion> rank(List<Candidate> candidates, long gapPaise, int limit) {
        if (gapPaise <= 0 || limit <= 0) return List.of();
        double priceWeight = priceWeightForGap(gapPaise);
        var ranked = new ArrayList<Suggestion>();
        for (Candidate item : candidates) {
            double repeat = 0;
            if (item.typicalDays() > 0) {
                double cycle = item.elapsedDays() / item.typicalDays();
                if (cycle < MIN_REPURCHASE_CYCLE) continue;
                repeat = item.repeatAffinity() * Math.min(1, cycle);
            }
            double topUp = item.topUp() * (0.5 + 0.5 * item.categoryAffinity());
            double relevance = Math.max(item.complement(), topUp);
            double personalFit = Math.max(repeat, item.categoryAffinity());
            double score = priceWeight * priceFit(item.pricePaise(), gapPaise)
                    + (1 - priceWeight) * (0.5 * relevance + 0.5 * personalFit);
            var signals = new ArrayList<String>();
            if (item.complement() > 0) signals.add("BASKET_COMPLEMENT");
            if (repeat > 0) signals.add("DUE_REPEAT");
            if (item.topUp() > 0) signals.add(item.popularFallback() ? "STORE_POPULAR" : "CHECKOUT_TOP_UP");
            ranked.add(new Suggestion(item.sku(), item.name(), item.category(), item.pricePaise(), score,
                    Math.max(0, gapPaise - item.pricePaise()), signals));
        }

        ranked.sort(Comparator.comparingDouble(Suggestion::score).reversed().thenComparing(Suggestion::sku));
        return selectShelf(ranked, limit);
    }

    private static List<Suggestion> selectShelf(List<Suggestion> ranked, int limit) {
        var categoryCounts = new HashMap<String, Integer>();
        var shelf = new ArrayList<Suggestion>();
        for (Suggestion suggestion : ranked) {
            if (categoryCounts.getOrDefault(suggestion.category(), 0) >= MAX_ITEMS_PER_CATEGORY) continue;
            shelf.add(suggestion);
            categoryCounts.merge(suggestion.category(), 1, Integer::sum);
            if (shelf.size() == limit) break;
        }
        return shelf;
    }

    private static double priceWeightForGap(long gapPaise) {
        double position = (double) (gapPaise - SMALL_GAP_PAISE) / (LARGE_GAP_PAISE - SMALL_GAP_PAISE);
        return SMALL_GAP_PRICE_WEIGHT
                - Math.clamp(position, 0, 1) * (SMALL_GAP_PRICE_WEIGHT - LARGE_GAP_PRICE_WEIGHT);
    }

    private static double priceFit(long pricePaise, long gapPaise) {
        double ratio = (double) pricePaise / gapPaise;
        if (ratio < 1) return 0.75 * ratio;
        return Math.exp(1 - ratio);
    }
}
