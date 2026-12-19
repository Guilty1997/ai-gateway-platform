package com.aigw.gateway.core.id;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class IdGeneratorTest {

    private final IdGenerator ids = new IdGenerator(Clock.fixed(Instant.now(), ZoneOffset.UTC));

    @Test
    void formatsMatchDesign() {
        assertThat(ids.appId()).matches("^app_[A-Za-z0-9]{16}$");
        assertThat(ids.requestId()).matches("^req_[A-Za-z0-9]{20}$");
        assertThat(ids.conversationId()).matches("^conv_[0-9a-f]{32}$");
        assertThat(ids.invocationId()).matches("^inv_[0-9A-HJKMNP-TV-Z]{26}$");
        assertThat(ids.callId()).matches("^call_[0-9A-HJKMNP-TV-Z]{26}$");
        assertThat(ids.secret()).matches("^[A-Za-z0-9_-]{43}$");
        assertThat(ids.ticket()).matches("^[A-Za-z0-9_-]{43}$");
    }

    @Test
    void identifiersAreUnique() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            assertThat(seen.add(ids.ulid())).isTrue();
            assertThat(seen.add(ids.secret())).isTrue();
        }
    }

    @Test
    void ulidPrefixEncodesTimestamp() {
        long millis = 1_700_000_000_000L;
        IdGenerator fixed = new IdGenerator(Clock.fixed(Instant.ofEpochMilli(millis), ZoneOffset.UTC));
        String ulid = fixed.ulid();
        String timePart = ulid.substring(0, 10);
        String alphabet = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
        long decoded = 0;
        for (char c : timePart.toCharArray()) {
            decoded = decoded * 32 + alphabet.indexOf(c);
        }
        assertThat(decoded).isEqualTo(millis);
    }
}
