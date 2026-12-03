package com.example.cart;

import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Tag(name = "Cart recommendations")
@RequestMapping("/api/stores/{storeId}")
class StoreApi {
    record Product(@NotBlank String name, @NotBlank String category, @Positive long pricePaise,
                   @NotNull Boolean inStock, @NotNull Boolean offerEligible) {}

    record OrderItem(@NotBlank String sku, @Positive int quantity, boolean addedAtCheckout) {}

    record CompletedOrder(@NotBlank String shopperId, @NotNull @PastOrPresent OffsetDateTime completedAt,
                          @NotEmpty @Size(max = 500) List<@NotNull @Valid OrderItem> items) {}

    record Cart(@NotBlank String shopperId, @NotNull @Size(max = 500) Set<@NotBlank String> basketSkus,
                @NotNull @PositiveOrZero Long gapPaise, @Min(1) @Max(50) Integer limit) {}

    record Shelf(long gapPaise, List<CartRecommender.Suggestion> recommendations) {}

    private final OrderHistory history;

    StoreApi(OrderHistory history) {
        this.history = history;
    }

    @PutMapping("/products/{sku}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Register or update a product",
            description = "Set the SKU path parameter to match the selected example. Prices are in paise.")
    void putProduct(@Parameter(example = "swagger-demo") @PathVariable String storeId,
                    @Parameter(example = "pasta") @PathVariable String sku,
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                            mediaType = "application/json", examples = {
                            @ExampleObject(name = "Pasta", summary = "Pasta (SKU pasta)", value = """
                                    {"name":"Pasta","category":"Pantry","pricePaise":10000,"inStock":true,"offerEligible":true}
                                    """),
                            @ExampleObject(name = "Sauce", summary = "Tomato sauce (SKU sauce)", value = """
                                    {"name":"Tomato sauce","category":"Pantry","pricePaise":13500,"inStock":true,"offerEligible":true}
                                    """),
                            @ExampleObject(name = "Yoghurt", summary = "Plain yoghurt (SKU yoghurt)", value = """
                                    {"name":"Plain yoghurt","category":"Dairy","pricePaise":6000,"inStock":true,"offerEligible":true}
                                    """)}))
                    @Valid @RequestBody Product product) {
        history.saveProduct(storeId, sku, product);
    }

    @PutMapping("/orders/{orderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Record a completed order",
            description = "Register the three sample products first. Use a different order ID for each purchase. Reusing an ID replaces that order.")
    void putOrder(@Parameter(example = "swagger-demo") @PathVariable String storeId,
                  @Parameter(example = "swagger-order-1") @PathVariable String orderId,
                  @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                          mediaType = "application/json", examples = {
                          @ExampleObject(name = "First purchase", ref = "#/components/examples/FirstPurchase"),
                          @ExampleObject(name = "Second purchase", ref = "#/components/examples/SecondPurchase")}))
                  @Valid @RequestBody CompletedOrder order) {
        var skus = new HashSet<String>();
        for (var item : order.items()) {
            if (!skus.add(item.sku())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Include each SKU once and use quantity.");
            }
        }
        history.saveOrder(storeId, orderId, order, skus);
    }

    @PostMapping("/recommendations")
    @Operation(summary = "Recommend items for a cart gap",
            description = "Compare the same shopper and basket across offer gaps, or edit gapPaise to try your own amount. One rupee is 100 paise.")
    Shelf recommend(@Parameter(example = "swagger-demo") @PathVariable String storeId,
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                            mediaType = "application/json", examples = {
                            @ExampleObject(name = "Small gap", summary = "₹59 gap", value = """
                                    {"shopperId":"alex","basketSkus":["pasta"],"gapPaise":5900,"limit":3}
                                    """),
                            @ExampleObject(name = "Exact fit", summary = "₹135 gap", value = """
                                    {"shopperId":"alex","basketSkus":["pasta"],"gapPaise":13500,"limit":3}
                                    """),
                            @ExampleObject(name = "Large gap", summary = "₹412 gap", value = """
                                    {"shopperId":"alex","basketSkus":["pasta"],"gapPaise":41200,"limit":3}
                                    """),
                            @ExampleObject(name = "Threshold reached", summary = "₹0 gap", value = """
                                    {"shopperId":"alex","basketSkus":["pasta"],"gapPaise":0,"limit":3}
                                    """)}))
                    @Valid @RequestBody Cart cart) {
        if (cart.gapPaise() == 0) return new Shelf(0, List.of());
        var candidates = history.candidates(storeId, cart.shopperId(), cart.basketSkus());
        return new Shelf(cart.gapPaise(), CartRecommender.rank(candidates, cart.gapPaise(),
                cart.limit() == null ? 5 : cart.limit()));
    }
}
