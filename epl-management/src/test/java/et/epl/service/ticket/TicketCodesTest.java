package et.epl.service.ticket;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Stage 15A: random codes, HMAC-signed QR text, phone numbers (no Spring). */
class TicketCodesTest {

    private final TicketCodes codes = new TicketCodes("unit-test-secret-0123456789-abcdefghij");

    @Test
    void signedQrTextRoundTripAndTampering() {
        String code = codes.newTicketCode();
        assertTrue(code.matches("[0-9a-f]{32}"));
        String qr = codes.qrText(code);
        assertEquals(code, codes.verify(qr).orElseThrow());
        assertTrue(codes.verify(qr.replace(code, codes.newTicketCode())).isEmpty(), "edited code");
        assertTrue(codes.verify(qr.substring(0, qr.length() - 1) + (qr.endsWith("A") ? "B" : "A")).isEmpty(), "edited signature");
        assertTrue(new TicketCodes("another-secret-0123456789-abcdefghijkl").verify(qr).isEmpty(), "other secret");
        assertTrue(codes.verify("EPLT1." + code).isEmpty());
        assertTrue(codes.verify(null).isEmpty());
    }

    @Test
    void codesAreRandomAndTheSecretIsRequired() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            String o = codes.newOrderCode();
            assertTrue(o.matches("[2-9A-HJKMNP-Z]{16}"), o);
            assertTrue(seen.add(o));
        }
        assertThrows(IllegalStateException.class, () -> new TicketCodes(""));
        assertThrows(IllegalStateException.class, () -> new TicketCodes("too-short"));
    }

    @Test
    void ethiopianMobileNumbers() {
        assertEquals("+251911223344", PhoneNumbers.normalise("0911223344").orElseThrow());
        assertEquals("+251911223344", PhoneNumbers.normalise("+251 911 22 33 44").orElseThrow());
        assertTrue(PhoneNumbers.normalise("0811223344").isEmpty());
        assertTrue(PhoneNumbers.normalise("+25191122334").isEmpty());
        assertTrue(PhoneNumbers.normalise("+447946000000").isEmpty());
        assertEquals("+251 91 *** **44", PhoneNumbers.masked("+251911223344"));
    }
}
