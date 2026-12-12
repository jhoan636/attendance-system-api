package com.aulataller.attendance.web;

import com.aulataller.attendance.config.RateLimitProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * Contadores de ventana fija en memoria (la API corre en una sola instancia).
 * No usa hilos ni tareas programadas: las entradas vencidas se eliminan al recibir peticiones,
 * de modo que no impide que el servicio duerma.
 */
@Slf4j
@Component
public class RateLimiter {

    private static final long CLEANUP_INTERVAL_MILLIS = 60_000;

    private record Window(long expiresAt, int count) {
    }

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong nextCleanup = new AtomicLong();
    private final int maxEntries;
    private final LongSupplier clock;

    @Autowired
    public RateLimiter(RateLimitProperties properties) {
        this(properties.maxEntries(), System::currentTimeMillis);
    }

    RateLimiter(int maxEntries, LongSupplier clock) {
        this.maxEntries = Math.max(1, maxEntries);
        this.clock = clock;
    }

    /**
     * Resultado de contar un evento.
     *
     * @param retryAfterSeconds 0 si queda dentro del límite; si lo supera, los segundos que
     *                          faltan para que termine la ventana
     * @param firstRejection    verdadero solo en el primer rechazo de la ventana
     */
    public record Result(long retryAfterSeconds, boolean firstRejection) {
        public boolean allowed() {
            return retryAfterSeconds == 0;
        }
    }

    /** Cuenta un evento para la clave. */
    public Result acquire(String key, int limit, Duration window) {
        long now = clock.getAsLong();
        cleanUp(now);
        Window current = windows.compute(key, (k, existing) ->
                existing == null || existing.expiresAt() <= now
                        ? new Window(now + window.toMillis(), 1)
                        : new Window(existing.expiresAt(), Math.min(existing.count() + 1, Integer.MAX_VALUE - 1)));
        if (current.count() <= limit) {
            return new Result(0, false);
        }
        return new Result(secondsUntil(current.expiresAt(), now), current.count() == (long) limit + 1);
    }

    /**
     * Cuenta un evento para la clave.
     *
     * @return 0 si queda dentro del límite; si lo supera, los segundos que faltan para que
     * termine la ventana.
     */
    public long tryAcquire(String key, int limit, Duration window) {
        return acquire(key, limit, window).retryAfterSeconds();
    }

    /** Cuenta un evento sin aplicar límite (por ejemplo un intento fallido). */
    public void record(String key, Duration window) {
        tryAcquire(key, Integer.MAX_VALUE, window);
    }

    /**
     * Consulta sin contar: segundos de bloqueo restantes si la clave ya acumuló {@code limit}
     * eventos en su ventana, o 0 si no está bloqueada.
     */
    public long blockedFor(String key, int limit) {
        long now = clock.getAsLong();
        Window current = windows.get(key);
        if (current == null || current.expiresAt() <= now || current.count() < limit) {
            return 0;
        }
        return secondsUntil(current.expiresAt(), now);
    }

    int size() {
        return windows.size();
    }

    private void cleanUp(long now) {
        long due = nextCleanup.get();
        boolean periodic = now >= due && nextCleanup.compareAndSet(due, now + CLEANUP_INTERVAL_MILLIS);
        if (!periodic && windows.size() < maxEntries) {
            return;
        }
        windows.values().removeIf(window -> window.expiresAt() <= now);
        if (windows.size() >= maxEntries) {
            // Demasiadas claves vivas a la vez (posible abuso con IP falsas): se prefiere perder
            // los contadores a dejar crecer la memoria.
            log.warn("Límite de peticiones: se alcanzó el máximo de {} entradas; se reinician los contadores", maxEntries);
            windows.clear();
        }
    }

    private static long secondsUntil(long expiresAt, long now) {
        return Math.max(1, (expiresAt - now + 999) / 1000);
    }
}
