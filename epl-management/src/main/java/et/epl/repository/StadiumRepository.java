package et.epl.repository;

import et.epl.entity.Stadium;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StadiumRepository extends JpaRepository<Stadium, Integer> {

    List<Stadium> findByCityOrderByName(String city);

    List<Stadium> findAllByOrderByNameAsc();

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Integer id);
}
