package et.epl.repository;

import et.epl.entity.Agent;
import et.epl.entity.enums.AgentStatus;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AgentRepository extends JpaRepository<Agent, Integer> {

    Optional<Agent> findByLicenceNo(String licenceNo);

    List<Agent> findByStatus(AgentStatus status);

    List<Agent> findAllByOrderByFullNameAsc();

    List<Agent> findByStatusOrderByFullNameAsc(AgentStatus status);

    boolean existsByLicenceNoIgnoreCase(String licenceNo);

    /** Suspend / reactivate: only from the expected status. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query("UPDATE Agent a SET a.status = :newStatus WHERE a.id = :id AND a.status = :expected")
    int changeStatus(@org.springframework.data.repository.query.Param("id") Integer id,
                     @org.springframework.data.repository.query.Param("expected") AgentStatus expected,
                     @org.springframework.data.repository.query.Param("newStatus") AgentStatus newStatus);
}
