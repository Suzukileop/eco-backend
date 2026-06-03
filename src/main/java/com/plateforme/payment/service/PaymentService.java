package com.plateforme.payment.service;

import com.plateforme.ecosystem.entity.NicheRequest;
import com.plateforme.ecosystem.entity.NicheStatus;
import com.plateforme.ecosystem.entity.PaymentStatus;
import com.plateforme.ecosystem.repository.NicheRequestRepository;
import com.plateforme.scheduler.dto.PublicationSlotDto;
import com.plateforme.scheduler.entity.ScheduledConfig;
import com.plateforme.scheduler.repository.ScheduledConfigRepository;
import com.plateforme.shared.exception.BusinessException;
import com.plateforme.shared.service.NotificationService;
import com.stripe.Stripe;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.Invoice;
import com.stripe.model.StripeObject;
import com.stripe.model.Subscription;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {

    @Value("${stripe.secret-key:}")
    private String stripeSecretKey;

    @Value("${stripe.webhook-secret:}")
    private String stripeWebhookSecret;

    /**
     * Si true et aucune clé Stripe, {@link #createCheckoutSession} n’appelle pas Stripe : enregistre un paiement
     * factice et active l’écosystème (développement / démo uniquement — jamais en prod avec de vraies données sensibles).
     */
    @Value("${app.payment.simulate-without-stripe:false}")
    private boolean simulateWithoutStripe;

    @Value("${app.frontend-url:http://localhost:3000}")
    private String frontendUrl;

    private final NicheRequestRepository nicheRequestRepository;
    private final ScheduledConfigRepository scheduledConfigRepository;
    private final NotificationService notificationService;

    @PostConstruct
    void initStripe() {
        if (stripeSecretKey != null && !stripeSecretKey.isBlank()) {
            Stripe.apiKey = stripeSecretKey;
        }
    }

    @Transactional
    public String createCheckoutSession(UUID requestId, UUID clientId) {
        boolean useSimulation = simulateWithoutStripe
                && (stripeSecretKey == null || stripeSecretKey.isBlank());
        if (!useSimulation) {
            ensureStripeConfigured();
        }

        NicheRequest nr = nicheRequestRepository.findByIdAndClient_Id(requestId, clientId)
                .orElseThrow(() -> new BusinessException("NICHE_REQUEST_NOT_FOUND",
                        "Demande introuvable"));

        if (nr.getStatus() != NicheStatus.VALIDATED) {
            throw new BusinessException("NICHE_NOT_VALIDATED",
                    "La demande doit être validée avant paiement");
        }

        if (nr.getMonthlyAmountCents() == null || nr.getMonthlyAmountCents() <= 0) {
            throw new BusinessException("INVALID_AMOUNT", "Montant mensuel invalide");
        }

        if (useSimulation) {
            return completeCheckoutInSimulation(requestId, nr);
        }

        String successUrl = frontendUrl + "/dashboard/requests/" + requestId + "?payment=success";
        String cancelUrl = frontendUrl + "/dashboard/requests/" + requestId + "?payment=cancelled";

        SessionCreateParams params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                .setSuccessUrl(successUrl)
                .setCancelUrl(cancelUrl)
                .addLineItem(SessionCreateParams.LineItem.builder()
                        .setQuantity(1L)
                        .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency("eur")
                                .setUnitAmount(nr.getMonthlyAmountCents().longValue())
                                .setRecurring(SessionCreateParams.LineItem.PriceData.Recurring.builder()
                                        .setInterval(SessionCreateParams.LineItem.PriceData.Recurring.Interval.MONTH)
                                        .build())
                                .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                        .setName("Écosystème : " + nr.getNicheTheme())
                                        .build())
                                .build())
                        .build())
                .putMetadata("nicheRequestId", requestId.toString())
                .putMetadata("clientId", clientId.toString())
                .build();

        try {
            Session session = Session.create(params);
            nr.setStripeSessionId(session.getId());
            nr.setPaymentStatus(PaymentStatus.PENDING_PAYMENT);
            nicheRequestRepository.save(nr);
            log.info("Session Stripe créée pour nicheRequest={} session={}", requestId, session.getId());
            return session.getUrl();
        } catch (Exception e) {
            log.error("Stripe checkout : {}", e.getMessage());
            throw new BusinessException("STRIPE_CHECKOUT_FAILED", "Impossible de créer la session de paiement");
        }
    }

    /**
     * Reproduit l’effet métier de {@code checkout.session.completed} sans appel Stripe.
     */
    private String completeCheckoutInSimulation(UUID requestId, NicheRequest nr) {
        String successUrl = frontendUrl + "/dashboard/requests/" + requestId + "?payment=success&simulated=true";
        nr.setStripeSessionId("sim_chk_" + requestId);
        nr.setPaymentStatus(PaymentStatus.PAID);
        nr.setPaidAt(LocalDateTime.now());
        nr.setStripeSubscriptionId("sim_sub_" + requestId);
        nicheRequestRepository.save(nr);
        log.warn(
                "Paiement SIMULÉ (app.payment.simulate-without-stripe=true, clé Stripe absente) — nicheRequest={} — ne pas utiliser en production",
                requestId);
        activateEcosystem(requestId);
        return successUrl;
    }

    @Transactional
    public void handleStripeWebhook(String payload, String sigHeader) {
        ensureStripeConfigured();
        if (stripeWebhookSecret == null || stripeWebhookSecret.isBlank()) {
            throw new BusinessException("WEBHOOK_NOT_CONFIGURED", "Webhook Stripe non configuré");
        }
        Event event;
        try {
            event = Webhook.constructEvent(payload, sigHeader, stripeWebhookSecret);
        } catch (SignatureVerificationException e) {
            log.warn("Signature Stripe invalide");
            throw new BusinessException("STRIPE_SIGNATURE_INVALID", "Signature webhook invalide");
        }

        log.info("Webhook Stripe type={}", event.getType());

        switch (event.getType()) {
            case "checkout.session.completed" -> handleCheckoutCompleted(event);
            case "invoice.payment_failed" -> handleInvoicePaymentFailed(event);
            case "customer.subscription.deleted" -> handleSubscriptionDeleted(event);
            default -> log.debug("Webhook Stripe ignoré : {}", event.getType());
        }
    }

    private void handleCheckoutCompleted(Event event) {
        Session session = unwrapStripeObject(event, Session.class);
        if (session == null) {
            return;
        }
        String nicheIdStr = session.getMetadata() != null ? session.getMetadata().get("nicheRequestId") : null;
        if (nicheIdStr == null) {
            log.warn("checkout.session.completed sans nicheRequestId");
            return;
        }
        UUID nicheId = UUID.fromString(nicheIdStr);
        NicheRequest nr = nicheRequestRepository.findById(nicheId)
                .orElseThrow(() -> new BusinessException("NICHE_REQUEST_NOT_FOUND",
                        "Demande introuvable : " + nicheId));

        nr.setPaymentStatus(PaymentStatus.PAID);
        nr.setPaidAt(LocalDateTime.now());
        String subId = session.getSubscription();
        if (subId != null) {
            nr.setStripeSubscriptionId(subId);
        }
        nicheRequestRepository.save(nr);

        activateEcosystem(nr.getId());
    }

    @Transactional
    public void activateEcosystem(UUID requestId) {
        NicheRequest nr = nicheRequestRepository.findById(requestId)
                .orElseThrow(() -> new BusinessException("NICHE_REQUEST_NOT_FOUND",
                        "Demande introuvable : " + requestId));

        nr.setStatus(NicheStatus.ACTIVE);
        nr.setActivatedAt(LocalDateTime.now());
        nicheRequestRepository.save(nr);

        if (scheduledConfigRepository.findByNicheRequest_Id(nr.getId()).isEmpty()) {
            ScheduledConfig cfg = new ScheduledConfig();
            cfg.setNicheRequest(nr);
            cfg.setClient(nr.getClient());
            cfg.setPublicationSlots(defaultPublicationSlots(nr));
            cfg.setPlatforms(nr.getPlatforms() != null ? new ArrayList<>(nr.getPlatforms()) : new ArrayList<>());
            scheduledConfigRepository.save(cfg);
        }

        notificationService.createAndSend(
                nr.getClient().getId(),
                "ECOSYSTEM_ACTIVE",
                "Écosystème activé",
                "Votre écosystème est activé ! Configurez votre planning.",
                "BOTH",
                nr.getId()
        );

        log.info("Écosystème activé pour nicheRequest={}", requestId);
    }

    private static List<PublicationSlotDto> defaultPublicationSlots(NicheRequest nr) {
        int n = nr.getNbPostsPerWeek() != null ? Math.max(1, Math.min(14, nr.getNbPostsPerWeek())) : 3;
        List<PublicationSlotDto> slots = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            slots.add(new PublicationSlotDto(i % 7, "09:00"));
        }
        return slots;
    }

    private void handleInvoicePaymentFailed(Event event) {
        Invoice invoice = unwrapStripeObject(event, Invoice.class);
        if (invoice == null || invoice.getSubscription() == null) {
            return;
        }
        nicheRequestRepository.findByStripeSubscriptionId(invoice.getSubscription())
                .ifPresentOrElse(nr -> {
                    nr.setPaymentStatus(PaymentStatus.FAILED);
                    nicheRequestRepository.save(nr);
                    notificationService.createAndSend(
                            nr.getClient().getId(),
                            "PAYMENT_FAILED",
                            "Échec de paiement",
                            "Le paiement de votre abonnement écosystème a échoué. Merci de mettre à jour votre moyen de paiement.",
                            "BOTH",
                            nr.getId()
                    );
                    log.warn("Paiement échoué pour niche {}", nr.getId());
                }, () -> log.warn("Invoice sans niche pour subscription {}", invoice.getSubscription()));
    }

    private void handleSubscriptionDeleted(Event event) {
        Subscription sub = unwrapStripeObject(event, Subscription.class);
        if (sub == null) {
            return;
        }
        nicheRequestRepository.findByStripeSubscriptionId(sub.getId())
                .ifPresentOrElse(nr -> {
                    nr.setStatus(NicheStatus.CANCELLED);
                    nicheRequestRepository.save(nr);
                    scheduledConfigRepository.findByNicheRequest_Id(nr.getId()).ifPresent(cfg -> {
                        cfg.setIsActive(false);
                        scheduledConfigRepository.save(cfg);
                    });
                    log.info("Abonnement Stripe résilié — niche {} annulée", nr.getId());
                }, () -> log.warn("Subscription deleted sans niche {}", sub.getId()));
    }

    private void ensureStripeConfigured() {
        if (stripeSecretKey == null || stripeSecretKey.isBlank()) {
            throw new BusinessException("STRIPE_NOT_CONFIGURED", "Stripe non configuré");
        }
    }

    private <T extends StripeObject> T unwrapStripeObject(Event event, Class<T> type) {
        try {
            return event.getDataObjectDeserializer().getObject()
                    .filter(type::isInstance)
                    .map(type::cast)
                    .orElse(null);
        } catch (Exception e) {
            log.warn("Impossible de désérialiser objet Stripe {} : {}", type.getSimpleName(), e.getMessage());
            return null;
        }
    }
}
