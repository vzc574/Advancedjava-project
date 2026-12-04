package et.epl.service;

import et.epl.dto.ComplaintForm;
import et.epl.entity.Complaint;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ComplaintStatus;
import et.epl.repository.ComplaintRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;

/**
 * Player complaints (usually unpaid wages), handled by the league admin.
 * Flow: OPEN -> IN_REVIEW ("Start review") -> RESOLVED ("Resolve", note required).
 * A player can have only one OPEN or IN_REVIEW complaint at a time.
 */
@Service
public class ComplaintService {

    private static final EnumSet<ComplaintStatus> ACTIVE = EnumSet.of(ComplaintStatus.OPEN, ComplaintStatus.IN_REVIEW);

    private final ComplaintRepository complaintRepository;
    private final PlayerRepository playerRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final Clock clock;

    public ComplaintService(ComplaintRepository complaintRepository, PlayerRepository playerRepository,
                            UserRepository userRepository, AuditService auditService, Clock clock) {
        this.complaintRepository = complaintRepository;
        this.playerRepository = playerRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
        this.clock = clock;
    }

    /** Domain events (et.epl.event), delivered to listeners AFTER the commit. Unit tests keep the no-op default. */
    private org.springframework.context.ApplicationEventPublisher domainEvents = e -> { };

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDomainEvents(org.springframework.context.ApplicationEventPublisher domainEvents) {
        this.domainEvents = domainEvents;
    }

    /** A player files a complaint. playerId comes from the logged-in user. */
    @Transactional
    public Complaint file(Integer playerId, Integer userId, ComplaintForm form, String ip) {
        if (complaintRepository.existsByPlayerIdAndStatusIn(playerId, ACTIVE)) {
            throw new BusinessRuleException(Msg.t("error.complaint.youAlreadyHaveAnOpen"));
        }
        Complaint c = new Complaint();
        c.setPlayer(playerRepository.getReferenceById(playerId));
        c.setSubject(form.getSubject().trim());
        c.setDescription(form.getDescription().trim());
        c.setAmountOwed(form.getAmountOwed());
        c.setStatus(ComplaintStatus.OPEN);
        complaintRepository.save(c);

        auditService.log(userId, AuditAction.CREATE, "complaints", c.getId(), null,
                AuditJson.of("status", "OPEN", "playerId", playerId, "subject", c.getSubject(),
                        "amountOwed", c.getAmountOwed()), ip);
        domainEvents.publishEvent(new et.epl.event.ComplaintStatusChangedEvent(c.getId(), playerId, clubOf(c), null, "OPEN", userId));
        return c;
    }

    @Transactional(readOnly = true)
    public List<Complaint> forPlayer(Integer playerId) {
        return complaintRepository.findByPlayerIdOrderByCreatedAtDesc(playerId);
    }

    @Transactional(readOnly = true)
    public boolean hasActiveComplaint(Integer playerId) {
        return complaintRepository.existsByPlayerIdAndStatusIn(playerId, ACTIVE);
    }

    /** admin/complaints: both filters optional. */
    @Transactional(readOnly = true)
    public List<Complaint> search(ComplaintStatus status, Integer clubId) {
        return complaintRepository.search(status, clubId);
    }

    @Transactional(readOnly = true)
    public Complaint get(Integer id) {
        Complaint c = complaintRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.complaint.complaintNotFound")));
        c.getPlayer().getFirstName();                     // load player and club for the page
        if (c.getPlayer().getClub() != null) {
            c.getPlayer().getClub().getName();
        }
        if (c.getResolvedBy() != null) {
            c.getResolvedBy().getFullName();
        }
        return c;
    }

    /** OPEN -> IN_REVIEW */
    @Transactional
    public void startReview(Integer id, Integer adminId, String ip) {
        Complaint c = get(id);
        if (c.getStatus() != ComplaintStatus.OPEN) {
            throw new BusinessRuleException(Msg.t("error.complaint.onlyOpenComplaintsCanBe", c.getStatus()));
        }
        if (complaintRepository.changeStatus(id, ComplaintStatus.OPEN, ComplaintStatus.IN_REVIEW) == 0) {
            throw new BusinessRuleException(Msg.t("error.complaint.thisComplaintWasChangedBy"));
        }
        auditService.log(adminId, AuditAction.UPDATE, "complaints", id,
                AuditJson.of("status", "OPEN"), AuditJson.of("status", "IN_REVIEW"), ip);
        domainEvents.publishEvent(new et.epl.event.ComplaintStatusChangedEvent(id, c.getPlayer().getId(), clubOf(c), "OPEN",
                "IN_REVIEW", adminId));
    }

    /** IN_REVIEW -> RESOLVED, with a required note. */
    @Transactional
    public void resolve(Integer id, Integer adminId, String note, String ip) {
        String cleanNote = note == null ? "" : note.trim();
        if (cleanNote.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.complaint.aResolutionNoteIsRequired"));
        }
        Complaint c = get(id);
        if (c.getStatus() != ComplaintStatus.IN_REVIEW) {
            throw new BusinessRuleException(Msg.t("error.complaint.startTheReviewFirstOnly", c.getStatus()));
        }
        int changed = complaintRepository.resolve(id, ComplaintStatus.IN_REVIEW, ComplaintStatus.RESOLVED, cleanNote,
                userRepository.getReferenceById(adminId), LocalDateTime.now(clock));
        if (changed == 0) {
            throw new BusinessRuleException(Msg.t("error.complaint.thisComplaintWasChangedBy"));
        }
        auditService.log(adminId, AuditAction.UPDATE, "complaints", id,
                AuditJson.of("status", "IN_REVIEW"), AuditJson.of("status", "RESOLVED", "note", cleanNote), ip);
        domainEvents.publishEvent(new et.epl.event.ComplaintStatusChangedEvent(id, c.getPlayer().getId(), clubOf(c), "IN_REVIEW",
                "RESOLVED", adminId));
    }

    private Integer clubOf(Complaint c) {
        var player = playerRepository.findById(c.getPlayer().getId()).orElse(null);
        return player == null || player.getClub() == null ? null : player.getClub().getId();
    }
}
