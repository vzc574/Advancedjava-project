package et.epl.repository;

import et.epl.entity.AlertReview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/** alert_reviews: INSERT ONLY (the government's review notes on alerts). */
public interface AlertReviewRepository extends JpaRepository<AlertReview, Integer> {

    boolean existsByAlertKey(String alertKey);

    @Query("SELECT r FROM AlertReview r JOIN FETCH r.reviewedBy")
    List<AlertReview> findAllWithReviewer();
}
