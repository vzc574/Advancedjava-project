package et.epl.service.ticket;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Random codes and the signed QR text of the digital tickets (Stage 15A).
 * <ul>
 *   <li>order code: 16 characters from a 31-letter alphabet without 0/O/1/I/L (about 79 random bits), shown to the buyer;</li>
 *   <li>ticket code: 128 random bits as 32 hex characters;</li>
 *   <li>QR text: {@code EPLT1.<ticket code>.<signature>}, signature = first 16 bytes of HMAC-SHA256(secret, ticket code),
 *       base64url. A gate rejects an invented or edited QR code with {@link #verify} WITHOUT a database query.</li>
 * </ul>
 * The secret comes from the environment variable TICKET_QR_SECRET (app.tickets.qr-secret, at least 32 characters).
 * Changing it makes every issued QR code invalid.
 */
@Component
public class TicketCodes {

    static final String PREFIX = "EPLT1";
    private static final char[] ORDER_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ".toCharArray();
    private static final int SIGNATURE_BYTES = 16;

    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;

    public TicketCodes(@Value("${app.tickets.qr-secret:}") String secret) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("Set the environment variable TICKET_QR_SECRET (at least 32 characters): "
                    + "it signs the QR codes of the tickets");
        }
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    public String newOrderCode() {
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            sb.append(ORDER_ALPHABET[random.nextInt(ORDER_ALPHABET.length)]);
        }
        return sb.toString();
    }

    public String newTicketCode() {
        byte[] b = new byte[16];
        random.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    /** The text inside the QR code of a ticket. */
    public String qrText(String ticketCode) {
        return PREFIX + "." + ticketCode + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(ticketCode));
    }

    /**
     * The ticket code if the text is a QR text signed with our secret, else empty (fake, edited, or not ours).
     * A bare 32-character ticket code (typed by hand at the gate) is NOT accepted here: see {@link #isTicketCode}.
     */
    public Optional<String> verify(String qrText) {
        if (qrText == null) {
            return Optional.empty();
        }
        String[] parts = qrText.trim().split("\\.");
        if (parts.length != 3 || !PREFIX.equals(parts[0]) || !isTicketCode(parts[1])) {
            return Optional.empty();
        }
        // compare the exact text (not the decoded bytes): base64 has several spellings of the same bytes
        String expected = Base64.getUrlEncoder().withoutPadding().encodeToString(sign(parts[1]));
        return MessageDigest.isEqual(parts[2].getBytes(StandardCharsets.US_ASCII), expected.getBytes(StandardCharsets.US_ASCII))
                ? Optional.of(parts[1]) : Optional.empty();
    }

    /** 32 lower-case hex characters. */
    public static boolean isTicketCode(String s) {
        return s != null && s.matches("[0-9a-f]{32}");
    }

    private byte[] sign(String ticketCode) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return Arrays.copyOf(mac.doFinal(ticketCode.getBytes(StandardCharsets.US_ASCII)), SIGNATURE_BYTES);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 not available", e);
        }
    }
}
