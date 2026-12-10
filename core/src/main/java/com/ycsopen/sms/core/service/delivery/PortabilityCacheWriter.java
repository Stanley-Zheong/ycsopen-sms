package com.ycsopen.sms.core.service.delivery;

import com.ycsopen.sms.core.service.tool.NumberAttributionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes the query cache independently so cache errors cannot poison task state updates. */
@Service
public class PortabilityCacheWriter {
    private final NumberAttributionService attribution;

    public PortabilityCacheWriter(NumberAttributionService attribution) {
        this.attribution = attribution;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void write(UpstreamPortabilityParser.ParseResult parsed) {
        attribution.savePortability(new NumberAttributionService.PortabilityRequest(
                parsed.mobile(), parsed.originalCarrier(), parsed.currentCarrier(), parsed.portedAt(),
                "UPSTREAM_RESPONSE", 86_400), "upstream-portability-parser");
    }
}
