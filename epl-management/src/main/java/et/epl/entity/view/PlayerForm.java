package et.epl.entity.view;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * READ-ONLY: MySQL view v_player_form (created by migration_v2.sql).
 * Current form: average rating of the player's last 10 rated matches. id = the player id.
 * {@code @Immutable} and the read-only repository make sure nothing is ever written to it.
 */
@Entity
@Immutable
@Table(name = "v_player_form")
@Getter
public class PlayerForm {

    @Id
    @Column(name = "id")
    private Integer id;

    @Column(name = "matches")
    private Long matches;

    @Column(name = "form_rating")
    private BigDecimal formRating;

    @Column(name = "last_match_date")
    private LocalDateTime lastMatchDate;

    protected PlayerForm() {
        // for JPA only
    }
}
