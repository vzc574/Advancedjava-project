package et.epl.service.medical;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.stereotype.Component;

/** Stage 16B: JPA converter that stores diagnosis / treatment encrypted with {@link MedicalCrypto} (AES-GCM). */
@Component
@Converter
public class MedicalEncryptedConverter implements AttributeConverter<String, String> {

    private final MedicalCrypto crypto;

    public MedicalEncryptedConverter(MedicalCrypto crypto) {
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
