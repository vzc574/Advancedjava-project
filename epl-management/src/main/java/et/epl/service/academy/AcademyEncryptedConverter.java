package et.epl.service.academy;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.stereotype.Component;

/** Stage 17A: JPA converter that stores guardian data encrypted with {@link AcademyCrypto} (AES-GCM). */
@Component
@Converter
public class AcademyEncryptedConverter implements AttributeConverter<String, String> {

    private final AcademyCrypto crypto;

    public AcademyEncryptedConverter(AcademyCrypto crypto) {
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
