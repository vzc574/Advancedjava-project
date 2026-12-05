package et.epl.service.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM for confidential text columns (Stage 16A integrity reporters, Stage 16B medical diagnosis / treatment).
 * Stored text: "v1:" + base64(12-byte random IV + ciphertext + 16-byte tag). A wrong key or a changed value fails the
 * GCM tag check and is never shown as plain text.
 */
public final class AesGcm {

    static final String PREFIX = "v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;

    private AesGcm(byte[] raw) {
        this.key = new SecretKeySpec(raw, "AES");
    }

    /** From a base64 key of exactly 32 bytes; otherwise IllegalStateException naming the property and variable. */
    public static AesGcm fromBase64(String base64Key, String property, String variable) {
        return new AesGcm(rawKey(base64Key, property, variable));
    }

    /** The decoded key bytes (to compare two keys); IllegalStateException if invalid. */
    public static byte[] rawKey(String base64Key, String property, String variable) {
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key == null ? "" : base64Key.trim());
        } catch (IllegalArgumentException e) {
            raw = new byte[0];
        }
        if (raw.length != 32) {
            throw new IllegalStateException(property + " (" + variable + ") must be base64 of 32 bytes,"
                    + " e.g. the output of: openssl rand -base64 32");
        }
        return raw;
    }

    public String encrypt(String plain) {
        if (plain == null) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] sealed = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + sealed.length).put(iv).put(sealed).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null) {
            return null;
        }
        if (!stored.startsWith(PREFIX)) {
            throw new IllegalStateException("Unknown encrypted value format");
        }
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES));
            return new String(c.doFinal(all, IV_BYTES, all.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("The encrypted value cannot be read (wrong key or changed data)", e);
        }
    }
}
