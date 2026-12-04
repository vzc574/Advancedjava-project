package et.epl.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageStorageServiceTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
    static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};
    static final byte[] WEBP = {'R', 'I', 'F', 'F', 40, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};
    static final byte[] PDF = "%PDF-1.7\n%test".getBytes();

    @TempDir
    Path dir;

    private Path publicFile(String url) {
        return dir.resolve("public").resolve(url.substring("/uploads/".length()));
    }

    @Test
    void storesImagesUnderRandomNames() throws Exception {
        ImageStorageService storage = new ImageStorageService(dir.toString());
        String png = storage.storeImage(new MockMultipartFile("photo", "me.png", "image/png", PNG), "players");
        String jpg = storage.storeImage(new MockMultipartFile("photo", "me.jpeg", "image/jpeg", JPG), "players");
        String webp = storage.storeImage(new MockMultipartFile("photo", "me", "application/octet-stream", WEBP), "clubs");

        assertTrue(png.matches("/uploads/players/[0-9a-f-]{36}\\.png"), png);
        assertTrue(jpg.endsWith(".jpg"));
        assertTrue(webp.matches("/uploads/clubs/[0-9a-f-]{36}\\.webp"), webp);
        assertTrue(Files.exists(publicFile(png)));
    }

    @Test
    void checksTheContentNotTheName() {
        ImageStorageService storage = new ImageStorageService(dir.toString());
        // a text file pretending to be a JPG
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> storage.storeImage(
                new MockMultipartFile("photo", "photo.jpg", "image/jpeg", "<script>alert(1)</script>".getBytes()), "players"));
        assertEquals("Only JPG, PNG or WEBP files are allowed.", e.getMessage());
        // a PDF is not an image
        assertThrows(BusinessRuleException.class, () -> storage.storeImage(
                new MockMultipartFile("photo", "photo.png", "image/png", PDF), "players"));
        // empty upload
        assertThrows(BusinessRuleException.class, () -> storage.storeImage(
                new MockMultipartFile("photo", "x.png", "image/png", new byte[0]), "players"));
    }

    @Test
    void svgAndRenamedProgramsAreRefused() {
        ImageStorageService storage = new ImageStorageService(dir.toString());
        // SVG can carry scripts: never accepted, whatever the name or type says
        byte[] svg = "<?xml version=\"1.0\"?><svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes();
        assertThrows(BusinessRuleException.class, () -> storage.storeImage(
                new MockMultipartFile("logo", "logo.svg", "image/svg+xml", svg), "clubs"));
        assertThrows(BusinessRuleException.class, () -> storage.storeImage(
                new MockMultipartFile("logo", "logo.png", "image/png", svg), "clubs"));
        // a Windows program renamed to .png (starts with "MZ")
        byte[] exe = {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0, 4, 0, 0, 0, (byte) 0xFF, (byte) 0xFF, 0, 0};
        assertThrows(BusinessRuleException.class, () -> storage.storeImage(
                new MockMultipartFile("photo", "setup.exe.png", "image/png", exe), "players"));
        assertThrows(BusinessRuleException.class, () -> storage.storeImage(
                new MockMultipartFile("photo", "photo.png", "image/png", exe), "players"));
        try (var files = Files.walk(dir)) {
            assertEquals(0, files.filter(Files::isRegularFile).count(), "nothing was written");
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void brandingImagesAreLimitedToOneMegabyte() {
        ImageStorageService storage = new ImageStorageService(dir.toString());
        long oneMb = 1024L * 1024;
        byte[] ok = new byte[(int) oneMb];
        System.arraycopy(PNG, 0, ok, 0, PNG.length);
        assertTrue(storage.storeImage(new MockMultipartFile("logo", "logo.png", "image/png", ok), "branding", oneMb)
                .startsWith("/uploads/branding/"));
        byte[] big = new byte[(int) oneMb + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> storage.storeImage(
                new MockMultipartFile("logo", "logo.png", "image/png", big), "branding", oneMb));
        assertTrue(e.getMessage().contains("1 MB"), e.getMessage());
    }

    @Test
    void imagesAreLimitedToTwoMegabytes() {
        ImageStorageService storage = new ImageStorageService(dir.toString());
        byte[] big = new byte[(int) ImageStorageService.MAX_IMAGE_BYTES + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        BusinessRuleException e = assertThrows(BusinessRuleException.class,
                () -> storage.storeImage(new MockMultipartFile("photo", "big.png", "image/png", big), "players"));
        assertEquals("The file is too big. The maximum is 2 MB.", e.getMessage());
    }

    @Test
    void replaceDeletesTheOldFile() {
        ImageStorageService storage = new ImageStorageService(dir.toString());
        String old = storage.storeImage(new MockMultipartFile("photo", "a.png", "image/png", PNG), "players");
        String now = storage.replaceImage(new MockMultipartFile("photo", "b.jpg", "image/jpeg", JPG), "players", old);
        assertFalse(Files.exists(publicFile(old)), "old photo deleted");
        assertTrue(Files.exists(publicFile(now)), "new photo saved");
    }

    @Test
    void deleteIgnoresPathsThatAreNotOurFiles() throws Exception {
        ImageStorageService storage = new ImageStorageService(dir.toString());
        Path secret = Files.writeString(dir.resolve("secret.txt"), "do not delete");
        storage.deleteImage("/uploads/../secret.txt");
        storage.deleteImage("/uploads/players/../../secret.txt");
        storage.deleteImage("http://example.com/x.png");
        assertTrue(Files.exists(secret));
        assertThrows(IllegalArgumentException.class, () -> storage.storeImage(
                new MockMultipartFile("photo", "a.png", "image/png", PNG), "../etc"));
    }

    @Test
    void receiptsArePrivateAndAllowPdfUpToFiveMegabytes() throws Exception {
        ImageStorageService storage = new ImageStorageService(dir.toString());
        String key = storage.storeReceipt(new MockMultipartFile("receipt", "r.pdf", "application/pdf", PDF));
        assertTrue(key.matches("receipts/[0-9a-f-]{36}\\.pdf"), key);
        assertTrue(Files.exists(dir.resolve("private").resolve(key)), "stored in the private folder");
        assertEquals("application/pdf", storage.receiptContentType(key));
        assertTrue(storage.loadReceipt(key).exists());
        // WEBP is not accepted for receipts
        assertThrows(BusinessRuleException.class, () -> storage.storeReceipt(
                new MockMultipartFile("receipt", "r.webp", "image/webp", WEBP)));
        // 4 MB PDF is fine for a receipt (but would be too big for an image)
        byte[] fourMb = new byte[4 * 1024 * 1024];
        System.arraycopy(PDF, 0, fourMb, 0, PDF.length);
        storage.storeReceipt(new MockMultipartFile("receipt", "big.pdf", "application/pdf", fourMb));
        // a crafted key cannot read other files
        assertThrows(BusinessRuleException.class, () -> storage.loadReceipt("receipts/../../secret.txt"));
    }
}
