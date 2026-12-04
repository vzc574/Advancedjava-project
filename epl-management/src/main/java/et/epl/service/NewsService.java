package et.epl.service;

import et.epl.dto.NewsForm;
import et.epl.dto.publicpages.NewsAdminRow;
import et.epl.dto.publicpages.NewsCard;
import et.epl.dto.publicpages.NewsDetail;
import et.epl.entity.News;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.NewsStatus;
import et.epl.repository.ClubRepository;
import et.epl.repository.NewsRepository;
import et.epl.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * News: public reading (published only) and the admin actions create, edit, publish, unpublish, delete.
 * The body is plain text; pages show it with th:text (escaped), so no HTML or script from an admin can run.
 * Every admin action is written to the audit log; publishing clears the public caches.
 */
@Service
public class NewsService {

    private final NewsRepository newsRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final ImageStorageService storage;
    private final AuditService auditService;
    private final PublicCacheService cacheService;
    private final Clock clock;

    public NewsService(NewsRepository newsRepository, ClubRepository clubRepository, UserRepository userRepository,
                       ImageStorageService storage, AuditService auditService, PublicCacheService cacheService, Clock clock) {
        this.newsRepository = newsRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.storage = storage;
        this.auditService = auditService;
        this.cacheService = cacheService;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ public

    @Transactional(readOnly = true)
    public List<NewsCard> latestPublished(int count) {
        return newsRepository.findByStatusOrderByPublishedAtDescIdDesc(NewsStatus.PUBLISHED, PageRequest.of(0, count))
                .stream().map(n -> new NewsCard(n.getId(), n.getTitle(), n.getSummary(), n.getImageUrl(), n.getPublishedAt(),
                        n.getClub() == null ? null : n.getClub().getName())).toList();
    }

    /** A published news item; drafts and unknown ids give 404. */
    @Transactional(readOnly = true)
    public NewsDetail publishedDetail(Integer id) {
        News n = newsRepository.findByIdAndStatus(id, NewsStatus.PUBLISHED)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return new NewsDetail(n.getId(), n.getTitle(), n.getSummary(), n.getBody(), n.getImageUrl(), n.getPublishedAt(),
                n.getClub() == null ? null : n.getClub().getId(), n.getClub() == null ? null : n.getClub().getName());
    }

    // ------------------------------------------------------------------ admin

    @Transactional(readOnly = true)
    public List<NewsAdminRow> adminList() {
        return newsRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
                .map(n -> new NewsAdminRow(n.getId(), n.getTitle(), n.getStatus(), n.getPublishedAt(), n.getCreatedAt(),
                        n.getAuthor().getFullName(), n.getClub() == null ? null : n.getClub().getName(),
                        n.getImageUrl() != null)).toList();
    }

    /** The edit form filled with the current values. */
    @Transactional(readOnly = true)
    public NewsForm formFor(Integer id) {
        News n = get(id);
        NewsForm f = new NewsForm();
        f.setTitle(n.getTitle());
        f.setSummary(n.getSummary());
        f.setBody(n.getBody());
        f.setClubId(n.getClub() == null ? null : n.getClub().getId());
        return f;
    }

    @Transactional(readOnly = true)
    public String imageUrl(Integer id) {
        return get(id).getImageUrl();
    }

    /** New news is saved as DRAFT; it is public only after "Publish". */
    @Transactional
    public News create(NewsForm form, Integer userId, String ip) {
        News n = new News();
        apply(n, form);
        n.setStatus(NewsStatus.DRAFT);
        n.setAuthor(userRepository.getReferenceById(userId));
        if (form.getImage() != null && !form.getImage().isEmpty()) {
            n.setImageUrl(storage.storeImage(form.getImage(), "news"));
        }
        newsRepository.save(n);
        auditService.log(userId, AuditAction.CREATE, "news", n.getId(), null,
                AuditJson.of("title", n.getTitle(), "status", "DRAFT", "image", n.getImageUrl() != null), ip);
        return n;
    }

    @Transactional
    public News update(Integer id, NewsForm form, Integer userId, String ip) {
        News n = get(id);
        String oldTitle = n.getTitle();
        apply(n, form);
        if (form.getImage() != null && !form.getImage().isEmpty()) {
            n.setImageUrl(storage.replaceImage(form.getImage(), "news", n.getImageUrl()));
        } else if (form.isRemoveImage() && n.getImageUrl() != null) {
            storage.deleteImage(n.getImageUrl());
            n.setImageUrl(null);
        }
        auditService.log(userId, AuditAction.UPDATE, "news", id, AuditJson.of("title", oldTitle),
                AuditJson.of("title", n.getTitle(), "image", n.getImageUrl() != null), ip);
        if (n.getStatus() == NewsStatus.PUBLISHED) {
            cacheService.evictAll();
        }
        return n;
    }

    @Transactional
    public void publish(Integer id, Integer userId, String ip) {
        News n = get(id);
        if (n.getStatus() == NewsStatus.PUBLISHED) {
            throw new BusinessRuleException(Msg.t("error.news.thisNewsIsAlreadyPublished"));
        }
        n.setStatus(NewsStatus.PUBLISHED);
        n.setPublishedAt(LocalDateTime.now(clock));
        auditService.log(userId, AuditAction.UPDATE, "news", id, AuditJson.of("status", "DRAFT"),
                AuditJson.of("status", "PUBLISHED", "publishedAt", n.getPublishedAt()), ip);
        cacheService.evictAll();
    }

    @Transactional
    public void unpublish(Integer id, Integer userId, String ip) {
        News n = get(id);
        if (n.getStatus() != NewsStatus.PUBLISHED) {
            throw new BusinessRuleException(Msg.t("error.news.thisNewsIsNotPublished"));
        }
        n.setStatus(NewsStatus.DRAFT);
        n.setPublishedAt(null);
        auditService.log(userId, AuditAction.UPDATE, "news", id, AuditJson.of("status", "PUBLISHED"),
                AuditJson.of("status", "DRAFT"), ip);
        cacheService.evictAll();
    }

    @Transactional
    public void delete(Integer id, Integer userId, String ip) {
        News n = get(id);
        String image = n.getImageUrl();
        newsRepository.delete(n);
        newsRepository.flush();
        storage.deleteImage(image);
        auditService.log(userId, AuditAction.DELETE, "news", id, AuditJson.of("title", n.getTitle(), "status", n.getStatus()),
                null, ip);
        cacheService.evictAll();
    }

    private News get(Integer id) {
        return newsRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.news.newsNotFound")));
    }

    private void apply(News n, NewsForm form) {
        n.setTitle(form.getTitle().trim());
        n.setSummary(form.getSummary().trim());
        n.setBody(form.getBody() == null || form.getBody().isBlank() ? null : form.getBody().trim());
        n.setClub(form.getClubId() == null ? null : clubRepository.findById(form.getClubId())
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.news.clubNotFound"))));
    }
}
