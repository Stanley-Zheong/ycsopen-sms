package com.ycsopen.sms.core.service.delivery;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UpstreamPortabilityParserTest {
    private final UpstreamPortabilityParser parser = new UpstreamPortabilityParser(new ObjectMapper());

    @Test
    void parsesStructuredPortabilityPayload() {
        var result = parser.parse("13800138000", """
                {"status":"ACCEPTED","mobile":"13800138000","numberPortability":{
                  "ported":true,"originalCarrier":"MOBILE","currentCarrier":"TELECOM","portedAt":"2026-12-09"
                }}
                """);

        assertThat(result.status()).isEqualTo(UpstreamPortabilityParser.Status.MATCHED);
        assertThat(result.mobile()).isEqualTo("13800138000");
        assertThat(result.originalCarrier()).isEqualTo("MOBILE");
        assertThat(result.currentCarrier()).isEqualTo("TELECOM");
    }

    @Test
    void treatsOrdinaryProviderResponseAsProcessedButNotMatched() {
        var result = parser.parse("13800138000", "{\"status\":\"ACCEPTED\",\"providerMessageId\":\"UP-1\"}");

        assertThat(result.status()).isEqualTo(UpstreamPortabilityParser.Status.NOT_MATCHED);
        assertThat(result.reasonCode()).isEqualTo("PORTABILITY_NOT_PRESENT");
    }

    @Test
    void rejectsPortabilityMarkerWithoutValidatedCarriers() {
        var result = parser.parse("13800138000", "{\"portability\":true,\"mobile\":\"13800138000\"}");

        assertThat(result.status()).isEqualTo(UpstreamPortabilityParser.Status.INVALID);
        assertThat(result.reasonCode()).isEqualTo("PORTABILITY_FIELDS_INCOMPLETE");
    }

    @Test
    void treatsStringFalsePortabilityFlagAsNotMatched() {
        var result = parser.parse("13800138000", "{\"ported\":\"false\",\"status\":\"ACCEPTED\"}");

        assertThat(result.status()).isEqualTo(UpstreamPortabilityParser.Status.NOT_MATCHED);
    }

    @Test
    void respectsNestedFalsePortabilityFlag() {
        var result = parser.parse("13800138000", """
                {"numberPortability":{"ported":false,"originalCarrier":"MOBILE","currentCarrier":"TELECOM"}}
                """);

        assertThat(result.status()).isEqualTo(UpstreamPortabilityParser.Status.NOT_MATCHED);
    }
}
