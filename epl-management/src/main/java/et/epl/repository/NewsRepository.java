package et.epl.repository;

import et.epl.entity.News;
import et.epl.entity.enums.NewsStatus;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NewsRepository extends JpaRepository<News, Integer> {

    // home page: the latest published news (PageRequest.of(0, 6))
    @EntityGraph(attributePaths = "club")
    List<News> findByStatusOrderByPublishedAtDescIdDesc(NewsStatus status, Pageable page);

    // public detail page: only published news can be opened
    @EntityGraph(attributePaths = "club")
    Optional<News> findByIdAndStatus(Integer id, NewsStatus status);

    // admin list: newest first, with author and club
    @EntityGraph(attributePaths = {"author", "club"})
    List<News> findAllByOrderByCreatedAtDescIdDesc();
}
