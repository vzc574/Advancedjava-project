package et.epl.repository;

import org.springframework.data.domain.Sort;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Base for repositories of MySQL VIEWS: only read methods, no save() or delete().
 * Extend it like:  interface TopScorerRepository extends ReadOnlyRepository<TopScorer, String>
 */
@NoRepositoryBean
public interface ReadOnlyRepository<T, ID> extends Repository<T, ID> {

    Optional<T> findById(ID id);

    List<T> findAll();

    List<T> findAll(Sort sort);

    long count();
}
