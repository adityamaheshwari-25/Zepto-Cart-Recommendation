package com.example.cart;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class CartApplication {
    public static void main(String[] args) {
        // Use the same purchase-day boundary everywhere, including the JDBC startup handshake.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(CartApplication.class, args);
    }
}
