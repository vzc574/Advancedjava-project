package et.epl.dto.publicpages;

import et.epl.entity.enums.NewsStatus;

import java.time.LocalDateTime;

/** One line of the /admin/news list. */
public record NewsAdminRow(
        Integer id,
        String title,
        NewsStatus status,
        LocalDateTime publishedAt,
        LocalDateTime createdAt,
        String authorName,
        String clubName,
        boolean hasImage) {
}
