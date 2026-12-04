package et.epl.event;

/** A transfer moved to a new status (seller / player decision, league approval or rejection, cancellation). */
public record TransferStatusChangedEvent(Integer transferId, Integer playerId, Integer fromClubId, Integer toClubId,
                                         String oldStatus, String newStatus, Integer changedBy) {
}
