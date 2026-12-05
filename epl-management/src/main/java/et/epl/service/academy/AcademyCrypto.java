package et.epl.service.academy;

import et.epl.service.crypto.AesGcm;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * Stage 17A: AES-256-GCM ({@link AesGcm}) for the guardian name and phone of youth players (mostly minors).
 * Key: app.academy.encryption-key from the environment variable ACADEMY_ENCRYPTION_KEY (base64 of 32 bytes). It must
 * differ from the integrity and the medical key. Without a valid, separate key the application does not start.
 */
@Component
public class AcademyCrypto {

    private final AesGcm aes;

    public AcademyCrypto(@Value("${app.academy.encryption-key:}") String base64Key,
                         @Value("${app.integrity.encryption-key:}") String integrityKey,
                         @Value("${app.medical.encryption-key:}") String medicalKey) {
        byte[] mine = AesGcm.rawKey(base64Key, "app.academy.encryption-key", "ACADEMY_ENCRYPTION_KEY");
        if (Arrays.equals(mine, rawOrEmpty(integrityKey)) || Arrays.equals(mine, rawOrEmpty(medicalKey))) {
            throw new IllegalStateException("ACADEMY_ENCRYPTION_KEY must differ from INTEGRITY_ENCRYPTION_KEY and MEDICAL_ENCRYPTION_KEY");
        }
        this.aes = AesGcm.fromBase64(base64Key, "app.academy.encryption-key", "ACADEMY_ENCRYPTION_KEY");
    }

    private static byte[] rawOrEmpty(String key) {
        try {
            return AesGcm.rawKey(key, "-", "-");
        } catch (IllegalStateException e) {
            return new byte[0];
        }
    }

    public String encrypt(String plain) {
        return aes.encrypt(plain);
    }

    public String decrypt(String stored) {
        return aes.decrypt(stored);
    }
}
