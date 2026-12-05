package et.epl.service;

import com.lowagie.text.pdf.PdfName;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.PdfStamper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Stage 16A: removes metadata that could identify a whistle-blower (camera, GPS position, author, software).
 * Images: decoded and encoded again, so only the pixels remain. PDF: the document information (author, creator,
 * title ...) and the XMP metadata stream are removed. A file that cannot be read is refused.
 */
final class MetadataStripper {

    private MetadataStripper() {
    }

    static byte[] strip(byte[] data, ImageStorageService.FileType type) throws IOException {
        return switch (type) {
            case PDF -> pdf(data);
            case JPG -> image(data, "jpg");
            case PNG -> image(data, "png");
            case WEBP -> throw new IOException("WEBP evidence is not supported");
        };
    }

    private static byte[] image(byte[] data, String format) throws IOException {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(data));
        if (img == null) {
            throw new IOException("Not a readable image");
        }
        if ("jpg".equals(format) && img.getColorModel().hasAlpha()) {
            BufferedImage rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
            rgb.createGraphics().drawImage(img, 0, 0, null);
            img = rgb;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(img, format, out)) {
            throw new IOException("Cannot write " + format);
        }
        return out.toByteArray();
    }

    private static byte[] pdf(byte[] data) throws IOException {
        PdfReader reader = new PdfReader(data);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            PdfStamper stamper = new PdfStamper(reader, out);
            Map<String, String> info = new HashMap<>();
            reader.getInfo().keySet().forEach(k -> info.put(k, null));
            stamper.setInfoDictionary(info);
            reader.getCatalog().remove(PdfName.METADATA);
            stamper.close();
            return out.toByteArray();
        } catch (RuntimeException e) {
            throw new IOException("Not a readable PDF", e);
        } finally {
            reader.close();
        }
    }
}
