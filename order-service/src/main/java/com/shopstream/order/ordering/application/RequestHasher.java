package com.shopstream.order.ordering.application;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Turns an order request into a short fingerprint. Same request, same fingerprint. */
@Component
public class RequestHasher {

    private final JsonMapper json;

    public RequestHasher(JsonMapper json) {
        this.json = json;
    }

    public String hash(NewOrder request) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(request));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java has SHA-256", e);
        }
    }
}
