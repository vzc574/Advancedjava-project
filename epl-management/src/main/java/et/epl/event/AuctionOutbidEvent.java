package et.epl.event;

import java.math.BigDecimal;

/** A club's leading bid was beaten by another club's higher bid. */
public record AuctionOutbidEvent(Integer listingId, Integer playerId, Integer outbidClubId, Integer newLeadingClubId,
                                 BigDecimal newAmount) {
}
