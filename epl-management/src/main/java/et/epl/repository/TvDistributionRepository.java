package et.epl.repository;

import et.epl.entity.TvDistribution;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** tv_distributions is INSERT ONLY (one row per club per league TV payment). */
public interface TvDistributionRepository extends JpaRepository<TvDistribution, Integer> {

    @EntityGraph(attributePaths = "club")
    List<TvDistribution> findByPaymentIdOrderByLeaguePositionAsc(Integer paymentId);

    // director/commercial TV tab: what the club got
    @EntityGraph(attributePaths = "payment")
    List<TvDistribution> findByClubIdOrderByCreatedAtDesc(Integer clubId);

    boolean existsByPaymentId(Integer paymentId);
}
