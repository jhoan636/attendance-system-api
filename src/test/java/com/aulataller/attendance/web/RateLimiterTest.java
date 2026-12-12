package com.aulataller.attendance.web;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterTest {

    private static final Duration MINUTE = Duration.ofMinutes(1);

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final RateLimiter limiter = new RateLimiter(100, now::get);

    @Test
    void permiteHastaElLimiteYLuegoInformaCuantoEsperar() {
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryAcquire("a", 3, MINUTE)).isZero();
        }
        now.addAndGet(20_000);

        assertThat(limiter.tryAcquire("a", 3, MINUTE)).isEqualTo(40);
    }

    @Test
    void soloElPrimerRechazoDeCadaVentanaSeMarcaParaElLog() {
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.acquire("a", 3, MINUTE).allowed()).isTrue();
        }
        assertThat(limiter.acquire("a", 3, MINUTE).firstRejection()).isTrue();
        assertThat(limiter.acquire("a", 3, MINUTE).firstRejection()).isFalse();
        assertThat(limiter.acquire("a", 3, MINUTE).allowed()).isFalse();

        // Ventana nueva: vuelve a avisar una vez.
        now.addAndGet(60_000);
        for (int i = 0; i < 3; i++) {
            limiter.acquire("a", 3, MINUTE);
        }
        assertThat(limiter.acquire("a", 3, MINUTE).firstRejection()).isTrue();
    }

    @Test
    void laVentanaSeReiniciaAlVencer() {
        for (int i = 0; i < 4; i++) {
            limiter.tryAcquire("a", 3, MINUTE);
        }
        now.addAndGet(60_000);

        assertThat(limiter.tryAcquire("a", 3, MINUTE)).isZero();
    }

    @Test
    void cadaClaveTieneSuContador() {
        assertThat(limiter.tryAcquire("a", 1, MINUTE)).isZero();
        assertThat(limiter.tryAcquire("a", 1, MINUTE)).isPositive();
        assertThat(limiter.tryAcquire("b", 1, MINUTE)).isZero();
    }

    @Test
    void blockedForConsultaSinContar() {
        Duration window = Duration.ofMinutes(15);
        assertThat(limiter.blockedFor("codigo", 2)).isZero();

        limiter.record("codigo", window);
        assertThat(limiter.blockedFor("codigo", 2)).isZero();
        limiter.record("codigo", window);

        assertThat(limiter.blockedFor("codigo", 2)).isEqualTo(900);
        assertThat(limiter.blockedFor("codigo", 2)).isEqualTo(900);

        now.addAndGet(window.toMillis());
        assertThat(limiter.blockedFor("codigo", 2)).isZero();
    }

    @Test
    void lasEntradasVencidasSeLimpianAlRecibirPeticiones() {
        for (int i = 0; i < 50; i++) {
            limiter.tryAcquire("ip-" + i, 10, MINUTE);
        }
        assertThat(limiter.size()).isEqualTo(50);

        now.addAndGet(120_000);
        limiter.tryAcquire("otra", 10, MINUTE);

        assertThat(limiter.size()).isEqualTo(1);
    }

    @Test
    void laMemoriaQuedaAcotadaAunqueLleguenMuchasIpDistintas() {
        for (int i = 0; i < 1_000; i++) {
            limiter.tryAcquire("ip-" + i, 10, MINUTE);
            assertThat(limiter.size()).isLessThanOrEqualTo(100);
        }
    }
}
