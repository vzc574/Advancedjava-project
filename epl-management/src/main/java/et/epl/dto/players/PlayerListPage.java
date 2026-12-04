package et.epl.dto.players;

import java.util.List;

/** One page of /players: 24 cards, paging and the values of the filter lists. */
public record PlayerListPage(List<PlayerCard> cards, int page, int totalPages, long total, List<Option> clubs,
                             List<String> nationalities, List<String> positions) {

    /** A club in the filter list. */
    public record Option(int id, String name) {
    }

    public boolean hasPrevious() {
        return page > 0;
    }

    public boolean hasNext() {
        return page + 1 < totalPages;
    }
}
