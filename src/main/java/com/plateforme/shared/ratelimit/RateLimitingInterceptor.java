package com.plateforme.shared.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
public class RateLimitingInterceptor implements HandlerInterceptor {

    /**
     * Rate limit POST /api/scheduler/posts : clé IP + username si JWT valide (UserDetails),
     * sinon IP seule si anonyme.
     */
    private final Map<String, Bucket> loginBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> signupBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> refreshBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> marketplaceBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> schedulerPostBuckets = new ConcurrentHashMap<>();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {

        String path = request.getRequestURI();
        String clientIp = getClientIp(request);

        Bucket bucket = resolveBucket(request, path, clientIp);
        if (bucket == null) {
            return true;
        }

        if (bucket.tryConsume(1)) {
            return true;
        }

        log.warn("Rate limit dépassé pour IP {} sur {}", clientIp, path);
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType("application/json");
        response.getWriter().write("""
                {"status":429,"error":"Too Many Requests","message":"Trop de tentatives. Veuillez réessayer dans une minute."}
                """);
        return false;
    }

    private Bucket resolveBucket(HttpServletRequest request, String path, String clientIp) {
        if (path.equals("/api/auth/login")) {
            return loginBuckets.computeIfAbsent(clientIp, k -> createLoginBucket());
        }
        if (path.equals("/api/auth/signup")) {
            return signupBuckets.computeIfAbsent(clientIp, k -> createSignupBucket());
        }
        if (path.equals("/api/auth/refresh")) {
            return refreshBuckets.computeIfAbsent(clientIp, k -> createRefreshBucket());
        }
        if (path.startsWith("/api/marketplace")) {
            return marketplaceBuckets.computeIfAbsent(clientIp, k -> createMarketplaceBucket());
        }
        if ("POST".equalsIgnoreCase(request.getMethod()) && "/api/scheduler/posts".equals(path)) {
            String key = buildSchedulerPostKey(clientIp);
            return schedulerPostBuckets.computeIfAbsent(key, k -> createSchedulerPostBucket());
        }
        return null;
    }

    private String buildSchedulerPostKey(String clientIp) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof UserDetails ud) {
            return clientIp + ":" + ud.getUsername();
        }
        return clientIp;
    }

    private Bucket createLoginBucket() {
        Bandwidth limit = Bandwidth.builder()
                .capacity(5)
                .refillIntervally(5, Duration.ofMinutes(1))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private Bucket createSignupBucket() {
        Bandwidth limit = Bandwidth.builder()
                .capacity(3)
                .refillIntervally(3, Duration.ofMinutes(1))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private Bucket createRefreshBucket() {
        Bandwidth limit = Bandwidth.builder()
                .capacity(30)
                .refillIntervally(30, Duration.ofMinutes(1))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private Bucket createMarketplaceBucket() {
        Bandwidth limit = Bandwidth.builder()
                .capacity(30)
                .refillIntervally(30, Duration.ofMinutes(1))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private Bucket createSchedulerPostBucket() {
        Bandwidth limit = Bandwidth.builder()
                .capacity(20)
                .refillIntervally(20, Duration.ofMinutes(1))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private String getClientIp(HttpServletRequest request) {
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isEmpty()) {
            return xForwardedFor.split(",")[0].trim();
        }
        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isEmpty()) {
            return xRealIp;
        }
        return request.getRemoteAddr();
    }
}
