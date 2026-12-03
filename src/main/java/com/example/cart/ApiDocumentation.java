package com.example.cart;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ApiDocumentation {
    @Bean
    OpenAPI cartApiDocumentation(ObjectMapper json) {
        var now = OffsetDateTime.now(ZoneOffset.UTC).withNano(0);
        var pasta = new StoreApi.OrderItem("pasta", 1, false);
        var sauce = new StoreApi.OrderItem("sauce", 1, false);
        var yoghurt = new StoreApi.OrderItem("yoghurt", 1, true);
        var first = new StoreApi.CompletedOrder("alex", now.minusDays(14), List.of(pasta, sauce));
        var second = new StoreApi.CompletedOrder("alex", now.minusDays(7), List.of(pasta, sauce, yoghurt));
        return new OpenAPI()
                .info(new Info().title("Cart recommendation API").version("1.0")
                        .description("Register products, record completed purchases, then compare cart gaps for the same shopper."))
                .components(new Components()
                        .addExamples("FirstPurchase", new Example().summary("First purchase (ID swagger-order-1)")
                                .value(json.valueToTree(first)))
                        .addExamples("SecondPurchase", new Example().summary("Second purchase (ID swagger-order-2)")
                                .value(json.valueToTree(second))));
    }
}
