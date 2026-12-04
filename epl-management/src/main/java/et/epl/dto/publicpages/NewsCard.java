package et.epl.dto.publicpages;

import java.time.LocalDateTime;

/** A published news item as a card on the home page. clubName is null for league news. */
public record NewsCard(Integer id, String title, String summary, String imageUrl, LocalDateTime publishedAt, String clubName) {
}
