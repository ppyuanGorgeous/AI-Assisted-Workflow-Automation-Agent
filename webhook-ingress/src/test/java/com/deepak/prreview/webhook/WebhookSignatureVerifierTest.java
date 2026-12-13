package com.deepak.prreview.webhook;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class WebhookSignatureVerifierTest {

    @Test
    void acceptsValidSignature() throws Exception {
        String secret = "test-secret";
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);
        WebhookSignatureVerifier verifier = new WebhookSignatureVerifier(secret);

        assertThat(verifier.isValid(payload, sign(secret, payload))).isTrue();
    }

    @Test
    void rejectsInvalidAndDisabledSignatures() {
        byte[] payload = "{}".getBytes(StandardCharsets.UTF_8);

        assertThat(new WebhookSignatureVerifier("test-secret")
                .isValid(payload, "sha256=deadbeef")).isFalse();
        assertThat(new WebhookSignatureVerifier("disabled")
                .isValid(payload, "sha256=deadbeef")).isFalse();
    }

    private String sign(String secret, byte[] payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + java.util.HexFormat.of().formatHex(mac.doFinal(payload));
    }
}
