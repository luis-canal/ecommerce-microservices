package br.edu.atitus.assistantapi.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limite de buscas por usuário em janela deslizante (padrão: 10 por minuto), em memória.
 * O contador não é compartilhado entre instâncias e zera quando o serviço reinicia.
 */
@Component
public class UserRateLimiter {

    private static final int CLEANUP_THRESHOLD = 10_000;

    private final Clock clock;
    private final int maxRequests;
    private final long windowMillis;
    private final Map<Long, Deque<Long>> requestsByUser = new ConcurrentHashMap<>();

    public UserRateLimiter(
            Clock clock,
            @Value("${assistant.rate-limit.requests:10}") int maxRequests,
            @Value("${assistant.rate-limit.window:60s}") Duration window
    ) {
        this.clock = clock;
        this.maxRequests = Math.max(1, maxRequests);
        this.windowMillis = Math.max(1, window.toMillis());
    }

    public void acquire(Long userId) {
        long now = clock.millis();
        if (requestsByUser.size() > CLEANUP_THRESHOLD) {
            requestsByUser.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    Long last = entry.getValue().peekLast();
                    return last == null || last <= now - windowMillis;
                }
            });
        }
        Deque<Long> timestamps = requestsByUser.computeIfAbsent(userId, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= now - windowMillis) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests) {
                long retryAfterMillis = timestamps.peekFirst() + windowMillis - now;
                throw new RateLimitExceededException(Math.max(1, (retryAfterMillis + 999) / 1000));
            }
            timestamps.addLast(now);
        }
    }
}
