package et.epl.dto.publicpages;

import java.time.LocalDateTime;

/** One published news item on /news/{id}. body is plain text (shown with th:text, so it is escaped). */
public record NewsDetail(
        Integer id,
        String title,
        String summary,
        String body,
        String imageUrl,
        LocalDateTime publishedAt,
        Integer clubId,
        String clubName) {
}
