package com.ycsopen.sms.core.service.delivery;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Drains portability parse tasks independently from message delivery state transitions. */
@Component
public class PortabilityParseScheduler {
    private static final Logger log = LoggerFactory.getLogger(PortabilityParseScheduler.class);
    private final PortabilityParseTaskService tasks;

    public PortabilityParseScheduler(PortabilityParseTaskService tasks) {
        this.tasks = tasks;
    }

    @Scheduled(fixedDelayString = "${ycsopen.portability.parse-delay-ms:100}")
    public void tick() {
        try {
            tasks.processNext();
        } catch (RuntimeException failure) {
            log.error("Portability parse scheduler tick failed", failure);
        }
    }
}
