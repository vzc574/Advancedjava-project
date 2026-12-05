package et.epl.repository;

import et.epl.entity.TicketSettlement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Ticket settlements (Stage 15A), INSERT ONLY. */
public interface TicketSettlementRepository extends JpaRepository<TicketSettlement, Integer> {

    Optional<TicketSettlement> findByFixtureId(Integer fixtureId);

    boolean existsByFixtureId(Integer fixtureId);

    List<TicketSettlement> findByFixtureIdIn(Collection<Integer> fixtureIds);
}
