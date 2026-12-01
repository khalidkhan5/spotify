package com.spotifyclone.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Ping", description = "Is the API up?")
public class PingController {

    public record PingResponse(String status, Instant serverTime) {}

    @GetMapping("/ping")
    @Operation(summary = "Simple liveness check: returns ok and the server time")
    public PingResponse ping() {
        return new PingResponse("ok", Instant.now());
    }
}
