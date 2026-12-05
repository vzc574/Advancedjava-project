package et.epl.event;

/**
 * Stage 15A: a fixture was postponed by the admin (FixtureService.postpone). Published INSIDE that transaction;
 * TicketOrderService listens synchronously and cancels the fixture's ticket orders in the same transaction.
 */
public record FixturePostponedEvent(Integer fixtureId, Integer adminId, String ip) {
}
