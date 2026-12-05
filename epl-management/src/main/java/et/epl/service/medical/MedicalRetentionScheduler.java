package et.epl.service.medical;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Stage 16B: at 02:00 on the 1st of every month (Ethiopian time) lists the medical records past the retention period
 * (setting medical_retention_years after the player left the club) for the club's MEDICAL staff to review.
 * No automatic delete. Off with app.medical.retention-enabled=false (tests).
 */
@Component
@ConditionalOnProperty(name = "app.medical.retention-enabled", havingValue = "true", matchIfMissing = true)
public class MedicalRetentionScheduler {

    private static final Logger log = LoggerFactory.getLogger(MedicalRetentionScheduler.class);

    private final MedicalService medicalService;

    public MedicalRetentionScheduler(MedicalService medicalService) {
        this.medicalService = medicalService;
    }

    @Scheduled(cron = "0 0 2 1 * *", zone = "Africa/Addis_Ababa")
    public void monthly() {
        Map<Integer, Integer> due = medicalService.retentionReview();
        log.info("Medical retention review: records past retention per club {}", due);
    }
}
