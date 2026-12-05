package et.epl.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.PathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Saves uploaded files to the folder in application.properties (app.upload-dir):
 * <pre>
 *   uploads/public/players/3f2a...jpg   images, served to everyone at /uploads/players/3f2a...jpg (WebConfig)
 *   uploads/private/receipts/9c1e...pdf  receipts, NEVER served directly; a controller checks access first
 * </pre>
 * Rules:
 * - the type is checked from the file's first bytes (magic number), not from the name or the browser's type
 * - images: JPG, PNG or WEBP, max 2 MB; receipts: JPG, PNG or PDF, max 5 MB
 * - the stored name is a random UUID, so a user can never choose or overwrite a file name
 */
@Service
public class ImageStorageService {

    public static final String PUBLIC_URL_PREFIX = "/uploads/";
    public static final long MAX_IMAGE_BYTES = 2L * 1024 * 1024;
    public static final long MAX_RECEIPT_BYTES = 5L * 1024 * 1024;

    /** Allowed folder names for images: lower-case letters, digits and "-" (e.g. players, clubs, stadiums). */
    private static final Pattern FOLDER = Pattern.compile("[a-z0-9-]{1,30}");
    /** What a stored file name looks like: UUID + extension. */
    private static final Pattern STORED_NAME = Pattern.compile("[0-9a-f-]{36}\\.(jpg|png|webp|pdf)");

    public enum FileType {
        JPG(".jpg"), PNG(".png"), WEBP(".webp"), PDF(".pdf");

        final String extension;

        FileType(String extension) {
            this.extension = extension;
        }
    }

    private static final Set<FileType> IMAGE_TYPES = Set.of(FileType.JPG, FileType.PNG, FileType.WEBP);
    private static final Set<FileType> RECEIPT_TYPES = Set.of(FileType.JPG, FileType.PNG, FileType.PDF);
    private static final Set<FileType> DOCUMENT_TYPES = Set.of(FileType.PDF);

    private final Path publicRoot;
    private final Path privateRoot;

    public ImageStorageService(@Value("${app.upload-dir:uploads}") String uploadDir) {
        Path root = Path.of(uploadDir).toAbsolutePath().normalize();
        this.publicRoot = root.resolve("public");
        this.privateRoot = root.resolve("private");
        try {
            Files.createDirectories(publicRoot);
            Files.createDirectories(privateRoot);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create upload folder " + root, e);
        }
    }

    /** The folder that WebConfig serves at /uploads/** */
    public Path getPublicRoot() {
        return publicRoot;
    }

    // ------------------------------------------------------------------ images (public)

    /**
     * Saves an image and returns its URL path, e.g. "/uploads/players/3f2a....jpg" (store it in photo_url).
     *
     * @param folder players, clubs, stadiums, ...
     */
    public String storeImage(MultipartFile file, String folder) {
        checkFolder(folder);
        FileType type = check(file, IMAGE_TYPES, MAX_IMAGE_BYTES, "JPG, PNG or WEBP", "2 MB");
        String name = save(file, publicRoot.resolve(folder), type);
        return PUBLIC_URL_PREFIX + folder + "/" + name;
    }

    /** Like storeImage, with a smaller size limit (e.g. 1 MB for the league logo and the favicon). */
    public String storeImage(MultipartFile file, String folder, long maxBytes) {
        checkFolder(folder);
        FileType type = check(file, IMAGE_TYPES, Math.min(maxBytes, MAX_IMAGE_BYTES), "JPG, PNG or WEBP",
                (Math.min(maxBytes, MAX_IMAGE_BYTES) / 1024 / 1024) + " MB");
        String name = save(file, publicRoot.resolve(folder), type);
        return PUBLIC_URL_PREFIX + folder + "/" + name;
    }

    /** Saves the new image, then deletes the old one (if any). Returns the new URL path. */
    public String replaceImage(MultipartFile file, String folder, String oldUrl) {
        String newUrl = storeImage(file, folder);
        deleteImage(oldUrl);
        return newUrl;
    }

    /** Deletes an image by its URL path. Anything that is not one of our stored files is ignored. */
    public void deleteImage(String url) {
        if (url == null || !url.startsWith(PUBLIC_URL_PREFIX)) {
            return;
        }
        String[] parts = url.substring(PUBLIC_URL_PREFIX.length()).split("/");
        if (parts.length != 2 || !FOLDER.matcher(parts[0]).matches() || !STORED_NAME.matcher(parts[1]).matches()) {
            return;   // not a file this service created (or an attempt like ../../etc/passwd)
        }
        deleteQuietly(publicRoot.resolve(parts[0]).resolve(parts[1]));
    }

    // ------------------------------------------------------------------ receipts (private)

    /** Saves a receipt and returns its key, e.g. "receipts/9c1e....pdf" (store it in receipt_url). */
    public String storeReceipt(MultipartFile file) {
        FileType type = check(file, RECEIPT_TYPES, MAX_RECEIPT_BYTES, "JPG, PNG or PDF", "5 MB");
        return "receipts/" + save(file, privateRoot.resolve("receipts"), type);
    }

    /** Saves a signed contract (PDF only, max 5 MB) and returns its key, e.g. "documents/1b2c....pdf". */
    public String storeDocument(MultipartFile file) {
        FileType type = check(file, DOCUMENT_TYPES, MAX_RECEIPT_BYTES, "PDF", "5 MB");
        return "documents/" + save(file, privateRoot.resolve("documents"), type);
    }

    /** Stage 16A: max size of integrity evidence. */
    public static final long MAX_EVIDENCE_BYTES = 10L * 1024 * 1024;

    /**
     * Stage 16A: saves the evidence file of an integrity report in the PRIVATE folder and returns its key
     * ("evidence/<uuid>.<ext>"). JPG / PNG / PDF, max 10 MB. Metadata is removed where possible: images are decoded and
     * written again (no EXIF / GPS / camera data); a PDF loses its document information and XMP metadata.
     */
    public String storeEvidence(MultipartFile file) {
        FileType type = check(file, RECEIPT_TYPES, MAX_EVIDENCE_BYTES, "JPG, PNG or PDF", "10 MB");
        byte[] clean;
        try (InputStream in = file.getInputStream()) {
            clean = MetadataStripper.strip(in.readAllBytes(), type);
        } catch (IOException e) {
            throw new BusinessRuleException(Msg.t("error.imageStorage.unreadable"));
        }
        String name = UUID.randomUUID() + type.extension;
        Path dir = privateRoot.resolve("evidence");
        try {
            Files.createDirectories(dir);
            Files.write(dir.resolve(name).normalize(), clean);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save the uploaded file", e);
        }
        return "evidence/" + name;
    }

    /**
     * Stage 16B: a medical document (scan, report): JPG / PNG / PDF, max 10 MB, in the PRIVATE folder "medical"; metadata
     * removed like evidence. Returns its key "medical/<uuid>.<ext>".
     */
    public String storeMedicalDocument(MultipartFile file) {
        return storePrivateDocument(file, "medical");
    }

    /**
     * Stage 17A: a youth player's birth certificate or guardian consent: JPG / PNG / PDF, max 10 MB, in the PRIVATE folder
     * "academy", metadata removed. Returns its key "academy/<uuid>.<ext>".
     */
    public String storeAcademyDocument(MultipartFile file) {
        return storePrivateDocument(file, "academy");
    }

    private String storePrivateDocument(MultipartFile file, String folder) {
        FileType type = check(file, RECEIPT_TYPES, MAX_EVIDENCE_BYTES, "JPG, PNG or PDF", "10 MB");
        byte[] clean;
        try (InputStream in = file.getInputStream()) {
            clean = MetadataStripper.strip(in.readAllBytes(), type);
        } catch (IOException e) {
            throw new BusinessRuleException(Msg.t("error.imageStorage.unreadable"));
        }
        String name = UUID.randomUUID() + type.extension;
        Path dir = privateRoot.resolve(folder);
        try {
            Files.createDirectories(dir);
            Files.write(dir.resolve(name).normalize(), clean);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save the uploaded file", e);
        }
        return folder + "/" + name;
    }

    /** Opens a stored receipt or document. The CALLER must check that the user may see it. */
    public Resource loadReceipt(String key) {
        Path path = receiptPath(key);
        if (path == null || !Files.isRegularFile(path)) {
            throw new BusinessRuleException(Msg.t("error.imageStorage.fileNotFound"));
        }
        return new PathResource(path);
    }

    /** Content type for a stored receipt, from its (server-chosen) extension. */
    public String receiptContentType(String key) {
        if (key.endsWith(".pdf")) {
            return "application/pdf";
        }
        return key.endsWith(".png") ? "image/png" : "image/jpeg";
    }

    public void deleteReceipt(String key) {
        Path path = receiptPath(key);
        if (path != null) {
            deleteQuietly(path);
        }
    }

    /** receipts/<uuid>.<ext> or documents/<uuid>.pdf -> the file in the private folder; anything else -> null. */
    private Path receiptPath(String key) {
        if (key == null) {
            return null;
        }
        for (String folder : new String[]{"receipts", "documents", "evidence", "medical", "academy"}) {
            String prefix = folder + "/";
            if (key.startsWith(prefix) && STORED_NAME.matcher(key.substring(prefix.length())).matches()) {
                return privateRoot.resolve(folder).resolve(key.substring(prefix.length()));
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ shared

    private FileType check(MultipartFile file, Set<FileType> allowed, long maxBytes, String allowedText, String maxText) {
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.imageStorage.pleaseChooseAFile"));
        }
        if (file.getSize() > maxBytes) {
            throw new BusinessRuleException(Msg.t("error.imageStorage.theFileIsTooBig", maxText));
        }
        FileType type;
        try (InputStream in = file.getInputStream()) {
            type = detect(in.readNBytes(12));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the uploaded file", e);
        }
        if (type == null || !allowed.contains(type)) {
            throw new BusinessRuleException(Msg.t("error.imageStorage.onlyFilesAreAllowed", allowedText));
        }
        return type;
    }

    /** Recognises a file by its first bytes. Returns null for anything else. */
    static FileType detect(byte[] head) {
        if (startsWith(head, 0xFF, 0xD8, 0xFF)) {
            return FileType.JPG;
        }
        if (startsWith(head, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return FileType.PNG;
        }
        if (head.length >= 12 && startsWith(head, 'R', 'I', 'F', 'F')
                && Arrays.equals(Arrays.copyOfRange(head, 8, 12), new byte[]{'W', 'E', 'B', 'P'})) {
            return FileType.WEBP;
        }
        if (startsWith(head, '%', 'P', 'D', 'F', '-')) {
            return FileType.PDF;
        }
        return null;
    }

    private static boolean startsWith(byte[] data, int... expected) {
        if (data.length < expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if ((data[i] & 0xFF) != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private String save(MultipartFile file, Path dir, FileType type) {
        String name = UUID.randomUUID() + type.extension;
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve(name).normalize();
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save the uploaded file", e);
        }
        return name;
    }

    private void checkFolder(String folder) {
        if (folder == null || !FOLDER.matcher(folder).matches()) {
            throw new IllegalArgumentException("Invalid upload folder: " + folder);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            // the database no longer points to it; an orphan file is harmless
        }
    }
}
