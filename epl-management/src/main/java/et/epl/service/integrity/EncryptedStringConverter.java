package et.epl.service.integrity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.stereotype.Component;

/**
 * Stage 16A: JPA converter that stores a String column encrypted with {@link IntegrityCrypto} (AES-GCM).
 * Spring Boot lets Hibernate create converters through Spring, so the key is injected.
 */
@Component
@Converter
public class EncryptedStringConverter implements AttributeConverter<String, String> {

    private final IntegrityCrypto crypto;

    public EncryptedStringConverter(IntegrityCrypto crypto) {
        this.crypto = crypto;
    }

    @Override
    public String convertToDatabaseColumn(String attribute) {
        return attribute == null || attribute.isBlank() ? null : crypto.encrypt(attribute);
    }

    @Override
    public String convertToEntityAttribute(String dbData) {
        return crypto.decrypt(dbData);
    }
}
