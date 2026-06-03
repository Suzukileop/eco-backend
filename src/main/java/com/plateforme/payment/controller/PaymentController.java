package com.plateforme.payment.controller;

import com.plateforme.payment.dto.CheckoutUrlDto;
import com.plateforme.payment.service.PaymentService;
import com.plateforme.user.entity.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Payments", description = "Paiements Stripe — écosystème")
public class PaymentController {

    private final PaymentService paymentService;

    @Operation(summary = "Créer une session Checkout Stripe pour une demande niche validée")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "URL Checkout"),
            @ApiResponse(responseCode = "400", description = "Demande non éligible")
    })
    @PostMapping("/ecosystem/{requestId}/checkout")
    @PreAuthorize("hasRole('CLIENT')")
    public ResponseEntity<CheckoutUrlDto> createCheckout(@PathVariable UUID requestId) {
        UUID clientId = getCurrentUserId();
        String url = paymentService.createCheckoutSession(requestId, clientId);
        return ResponseEntity.ok(new CheckoutUrlDto(url));
    }

    @Operation(summary = "Webhook Stripe (signature)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK"),
            @ApiResponse(responseCode = "400", description = "Signature invalide")
    })
    @PostMapping("/webhook/stripe")
    public ResponseEntity<String> stripeWebhook(
            @RequestBody String payload,
            @RequestHeader(value = "Stripe-Signature", required = false) String sigHeader) {
        paymentService.handleStripeWebhook(payload, sigHeader);
        return ResponseEntity.ok("OK");
    }

    private UUID getCurrentUserId() {
        User user = (User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return user.getId();
    }
}
