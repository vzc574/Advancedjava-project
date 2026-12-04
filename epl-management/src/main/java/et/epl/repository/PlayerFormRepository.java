package et.epl.repository;

import et.epl.entity.view.PlayerForm;

import java.util.Collection;
import java.util.List;

/** Read-only: MySQL view v_player_form (id = player id). */
public interface PlayerFormRepository extends ReadOnlyRepository<PlayerForm, Integer> {

    // form of a whole squad in one query
    List<PlayerForm> findByIdIn(Collection<Integer> playerIds);
}
