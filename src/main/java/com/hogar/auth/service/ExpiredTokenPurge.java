package com.hogar.auth.service;

import com.hogar.auth.repository.EmailTokenRepository;
import com.hogar.auth.repository.RefreshTokenRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Borra a diario los refresh tokens y enlaces de email caducados, para que las tablas no crezcan sin fin.
 * Los revocados se conservan hasta que caducan: hacen falta para detectar su reutilización. Con varias
 * instancias se ejecuta en todas, sin problema: borrar es idempotente.
 */
@Service
class ExpiredTokenPurge {

    private static final Logger log = LoggerFactory.getLogger(ExpiredTokenPurge.class);

    static final Duration GRACE = Duration.ofDays(1);

    private final RefreshTokenRepository refreshTokens;
    private final EmailTokenRepository emailTokens;
    private final Clock clock;

    ExpiredTokenPurge(RefreshTokenRepository refreshTokens, EmailTokenRepository emailTokens, Clock clock) {
        this.refreshTokens = refreshTokens;
        this.emailTokens = emailTokens;
        this.clock = clock;
    }

    @Scheduled(cron = "${hogar.security.token-purge-cron}", zone = "UTC")
    @Transactional
    void purge() {
        Instant limit = Instant.now(clock).minus(GRACE);
        log.info("Tokens caducados borrados: {} de sesión y {} de email",
                refreshTokens.deleteExpiredBefore(limit), emailTokens.deleteExpiredBefore(limit));
    }
}
