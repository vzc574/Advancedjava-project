package et.epl.service;

import et.epl.dto.ClubProfileRequestForm;
import et.epl.entity.Club;
import et.epl.entity.ClubProfileRequest;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ProfileRequestStatus;
import et.epl.repository.ClubProfileRequestRepository;
import et.epl.repository.ClubRepository;
import et.epl.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Club branding with approval: a director REQUESTS a new logo / colours / short description (one pending request per
 * club); the admin approves (the values are copied to the club, the old logo file is deleted only now) or rejects with
 * a note (the uploaded logo of the request is deleted, the club keeps its values). The club NAME is never part of it.
 */
@Service
public class ClubProfileService {

    private final ClubProfileRequestRepository requestRepository;
    private final ClubRepository clubRepository;
    private final UserRepository userRepository;
    private final ImageStorageService storage;
    private final PublicCacheService publicCache;
    private final AuditService auditService;
    private final Clock clock;

    public ClubProfileService(ClubProfileRequestRepository requestRepository, ClubRepository clubRepository,
                              UserRepository userRepository, ImageStorageService storage, PublicCacheService publicCache,
                              AuditService auditService, Clock clock) {
        this.requestRepository = requestRepository;
        this.clubRepository = clubRepository;
        this.userRepository = userRepository;
        this.storage = storage;
        this.publicCache = publicCache;
        this.auditService = auditService;
        this.clock = clock;
    }

    public record DirectorPage(Club club, ClubProfileRequest pending, List<ClubProfileRequest> history) {
    }

    @Transactional(readOnly = true)
    public DirectorPage directorPage(Integer clubId) {
        Club club = club(clubId);
        club.getName();
        List<ClubProfileRequest> all = requestRepository.findByClubFull(clubId);
        ClubProfileRequest pending = all.stream().filter(r -> r.getStatus() == ProfileRequestStatus.PENDING).findFirst().orElse(null);
        return new DirectorPage(club, pending, all.stream().filter(r -> r.getStatus() != ProfileRequestStatus.PENDING).toList());
    }

    public record AdminPage(List<ClubProfileRequest> pending, List<ClubProfileRequest> decided) {
    }

    @Transactional(readOnly = true)
    public AdminPage adminPage() {
        return new AdminPage(requestRepository.findByStatusFull(ProfileRequestStatus.PENDING), requestRepository.findRecentDecisions());
    }

    /** A new PENDING request of the director's club. At least one value must differ from the current profile. */
    @Transactional
    public ClubProfileRequest request(Integer clubId, ClubProfileRequestForm form, MultipartFile logo, Integer userId, String ip) {
        Club club = club(clubId);
        if (requestRepository.existsByClubIdAndStatus(clubId, ProfileRequestStatus.PENDING)) {
            throw new BusinessRuleException(Msg.t("error.clubProfile.pendingExists"));
        }
        String primary = color(form.getPrimaryColor());
        String secondary = color(form.getSecondaryColor());
        String description = blank(form.getShortDescription());
        boolean newLogo = logo != null && !logo.isEmpty();
        boolean changes = newLogo || (primary != null && !primary.equals(club.getPrimaryColor()))
                || (secondary != null && !secondary.equals(club.getSecondaryColor()))
                || (description != null && !description.equals(club.getShortDescription()));
        if (!changes) {
            throw new BusinessRuleException(Msg.t("error.clubProfile.nothingChanged"));
        }
        ClubProfileRequest r = new ClubProfileRequest();
        r.setClub(club);
        r.setPrimaryColor(primary);
        r.setSecondaryColor(secondary);
        r.setShortDescription(description);
        r.setRequestedBy(userRepository.getReferenceById(userId));
        if (newLogo) {
            String url = storage.storeImage(logo, "clubs");
            r.setLogoUrl(url);
            deleteIfRolledBack(url);
        }
        try {
            requestRepository.saveAndFlush(r);
        } catch (DataIntegrityViolationException e) {
            // two directors of the same club at the same moment: the unique index allows only one PENDING request
            throw new BusinessRuleException(Msg.t("error.clubProfile.pendingExists"));
        }
        auditService.log(userId, AuditAction.CREATE, "club_profile_requests", r.getId(), null,
                AuditJson.of("club", club.getName(), "logo", r.getLogoUrl(), "primaryColor", primary, "secondaryColor", secondary,
                        "shortDescription", description), ip);
        return r;
    }

    /** Copies the requested values to the club. The old logo file is deleted after the commit. */
    @Transactional
    public Club approve(Integer requestId, Integer adminId, String ip) {
        ClubProfileRequest r = pending(requestId);
        Club club = r.getClub();
        String old = snapshot(club);
        String oldLogo = club.getLogoUrl();
        if (r.getLogoUrl() != null) {
            club.setLogoUrl(r.getLogoUrl());
        }
        if (r.getPrimaryColor() != null) {
            club.setPrimaryColor(r.getPrimaryColor());
        }
        if (r.getSecondaryColor() != null) {
            club.setSecondaryColor(r.getSecondaryColor());
        }
        if (r.getShortDescription() != null) {
            club.setShortDescription(r.getShortDescription());
        }
        clubRepository.save(club);
        r.setStatus(ProfileRequestStatus.APPROVED);
        r.setReviewedBy(userRepository.getReferenceById(adminId));
        r.setReviewedAt(LocalDateTime.now(clock));
        requestRepository.save(r);
        auditService.log(adminId, AuditAction.APPROVE, "club_profile_requests", r.getId(), old, snapshot(club), ip);
        if (r.getLogoUrl() != null && oldLogo != null && !Objects.equals(oldLogo, r.getLogoUrl())) {
            afterCommit(() -> storage.deleteImage(oldLogo));
        }
        afterCommit(publicCache::evictAll);
        return club;
    }

    /** The club keeps its values; the logo uploaded for the request is deleted (it was never used). */
    @Transactional
    public ClubProfileRequest reject(Integer requestId, String note, Integer adminId, String ip) {
        if (note == null || note.isBlank()) {
            throw new BusinessRuleException(Msg.t("error.clubProfile.noteRequired"));
        }
        ClubProfileRequest r = pending(requestId);
        r.setStatus(ProfileRequestStatus.REJECTED);
        r.setReviewNote(note.trim());
        r.setReviewedBy(userRepository.getReferenceById(adminId));
        r.setReviewedAt(LocalDateTime.now(clock));
        requestRepository.save(r);
        auditService.log(adminId, AuditAction.REJECT, "club_profile_requests", r.getId(), AuditJson.of("status", "PENDING"),
                AuditJson.of("status", "REJECTED", "club", r.getClub().getName(), "note", r.getReviewNote()), ip);
        String logo = r.getLogoUrl();
        if (logo != null) {
            afterCommit(() -> storage.deleteImage(logo));
        }
        return r;
    }

    private ClubProfileRequest pending(Integer id) {
        ClubProfileRequest r = requestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.clubProfile.notFound")));
        if (r.getStatus() != ProfileRequestStatus.PENDING) {
            throw new BusinessRuleException(Msg.t("error.clubProfile.alreadyDecided"));
        }
        return r;
    }

    private Club club(Integer id) {
        return clubRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.club.notFound")));
    }

    /** "#c8102e" -> "#C8102E"; empty -> null (the form already checked the format). */
    static String color(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim().toUpperCase(Locale.ROOT);
        if (!v.matches("#[0-9A-F]{6}")) {
            throw new BusinessRuleException(Msg.t("validation.color"));
        }
        return v;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String snapshot(Club c) {
        return AuditJson.of("logo", c.getLogoUrl(), "primaryColor", c.getPrimaryColor(), "secondaryColor", c.getSecondaryColor(),
                "shortDescription", c.getShortDescription());
    }

    private static void afterCommit(Runnable r) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    r.run();
                }
            });
        } else {
            r.run();
        }
    }

    /** A file stored in this transaction is deleted again if the transaction rolls back. */
    private void deleteIfRolledBack(String url) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        storage.deleteImage(url);
                    }
                }
            });
        }
    }
}
