package et.epl.service.integrity;

import et.epl.service.crypto.AesGcm;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Stage 16A: AES-256-GCM ({@link AesGcm}) for the identity / contact of integrity reporters.
 * Key: app.integrity.encryption-key = base64 of 32 random bytes, from the environment variable INTEGRITY_ENCRYPTION_KEY
 * (e.g. {@code openssl rand -base64 32}). Without a valid key the application does not start.
 */
@Component
public class IntegrityCrypto {

    private final AesGcm aes;

    public IntegrityCrypto(@Value("${app.integrity.encryption-key:}") String base64Key) {
        this.aes = AesGcm.fromBase64(base64Key, "app.integrity.encryption-key", "INTEGRITY_ENCRYPTION_KEY");
    }

    public String encrypt(String plain) {
        return aes.encrypt(plain);
    }

    public String decrypt(String stored) {
        return aes.decrypt(stored);
    }
}
