package com.dormrepair.v2.core;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "app.v2.core.enabled", havingValue = "true")
class AppointmentExpiry {
    private final CoreService service;

    AppointmentExpiry(CoreService service) {
        this.service = service;
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
    void releaseExpiredAppointments() {
        service.expireAppointments();
    }
}
