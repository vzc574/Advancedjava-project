package et.epl.event;

/** A player's complaint was filed (OPEN), taken into review or resolved. */
public record ComplaintStatusChangedEvent(Integer complaintId, Integer playerId, Integer clubId, String oldStatus,
                                          String newStatus, Integer changedBy) {
}
