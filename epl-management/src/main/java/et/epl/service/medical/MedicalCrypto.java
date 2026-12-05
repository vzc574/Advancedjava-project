package et.epl.service.medical;

import et.epl.service.crypto.AesGcm;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * Stage 16B: AES-256-GCM ({@link AesGcm}) for the diagnosis and treatment of medical records.
 * Key: app.medical.encryption-key from the environment variable MEDICAL_ENCRYPTION_KEY (base64 of 32 bytes).
 * It must be a DIFFERENT key from the integrity key (a leak of one key must not open the other data).
 * Without a valid, separate key the application does not start.
 */
@Component
public class MedicalCrypto {

    private final AesGcm aes;

    public MedicalCrypto(@Value("${app.medical.encryption-key:}") String base64Key,
                         @Value("${app.integrity.encryption-key:}") String integrityKey) {
        byte[] mine = AesGcm.rawKey(base64Key, "app.medical.encryption-key", "MEDICAL_ENCRYPTION_KEY");
        byte[] other;
        try {
            other = AesGcm.rawKey(integrityKey, "app.integrity.encryption-key", "INTEGRITY_ENCRYPTION_KEY");
        } catch (IllegalStateException e) {
            other = new byte[0];
        }
        if (Arrays.equals(mine, other)) {
            throw new IllegalStateException("MEDICAL_ENCRYPTION_KEY must differ from INTEGRITY_ENCRYPTION_KEY");
        }
        this.aes = AesGcm.fromBase64(base64Key, "app.medical.encryption-key", "MEDICAL_ENCRYPTION_KEY");
    }

    public String encrypt(String plain) {
        return aes.encrypt(plain);
    }

    public String decrypt(String stored) {
        return aes.decrypt(stored);
    }
}
