package et.epl.repository;

import et.epl.entity.SponsorshipContract;
import et.epl.entity.enums.SponsorshipType;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/** sponsorship_contracts: never deleted - a contract is ended early instead (ended_on + end_reason). */
public interface SponsorshipContractRepository extends JpaRepository<SponsorshipContract, Integer> {

    List<SponsorshipContract> findByClubId(Integer clubId);

    // league-wide deals
    List<SponsorshipContract> findByClubIsNull();

    List<SponsorshipContract> findByEndDateBefore(LocalDate date);

    // director/commercial: the contracts of one club of some types, newest first
    List<SponsorshipContract> findByClubIdAndTypeInOrderByStartDateDescIdDesc(Integer clubId, Collection<SponsorshipType> types);

    // league TV contracts (club_id NULL)
    List<SponsorshipContract> findByClubIsNullAndTypeOrderByStartDateDescIdDesc(SponsorshipType type);
}
