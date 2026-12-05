package et.epl.repository;

import et.epl.entity.MedicalDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MedicalDocumentRepository extends JpaRepository<MedicalDocument, Integer> {

    @Query("SELECT d FROM MedicalDocument d JOIN FETCH d.record r JOIN FETCH r.player JOIN FETCH r.club WHERE d.id = :id")
    Optional<MedicalDocument> findFull(@Param("id") Integer id);

    @Query("SELECT d FROM MedicalDocument d WHERE d.record.id IN :recordIds ORDER BY d.uploadedAt")
    List<MedicalDocument> findByRecords(@Param("recordIds") List<Integer> recordIds);
}
