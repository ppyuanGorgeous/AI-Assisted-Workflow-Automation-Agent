package com.deepak.prreview.webhook;

import com.deepak.prreview.common.AgentException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class WebhookSignatureVerifier {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String SIGNATURE_PREFIX = "sha256=";
    private static final String DISABLED_SECRET = "disabled";

    private final byte[] secret;
    private final boolean enabled;

    public WebhookSignatureVerifier(String secret) {
        this.enabled = secret != null && !secret.isBlank() && !DISABLED_SECRET.equals(secret);
        this.secret = enabled ? secret.getBytes(StandardCharsets.UTF_8) : new byte[0];
    }

    public boolean isValid(byte[] payload, String suppliedSignature) {
        if (!enabled || suppliedSignature == null || !suppliedSignature.startsWith(SIGNATURE_PREFIX)) {
            return false;
        }
        byte[] expectedSignature = sign(payload).getBytes(StandardCharsets.US_ASCII);
        byte[] actualSignature = suppliedSignature.getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expectedSignature, actualSignature);
    }

    private String sign(byte[] payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret, HMAC_ALGORITHM));
            return SIGNATURE_PREFIX + java.util.HexFormat.of().formatHex(mac.doFinal(payload));
        } catch (GeneralSecurityException exception) {
            throw new AgentException("Failed to verify webhook signature", exception);
        }
    }
}
