package et.epl.service;

import et.epl.entity.Player;
import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.PlayerStatus;
import et.epl.repository.PlayerRepository;
import et.epl.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.EnumSet;
import java.util.List;

/**
 * Photos of players (uploaded by a director or manager of the player's OWN club, on the squad page) and profile
 * pictures of users (/profile). The admin can remove any photo with a reason. Every change is audited.
 * Files: ImageStorageService (type from the content, max 2 MB, random name, outside the application folder);
 * the old file is deleted only after the database change is committed.
 */
@Service
public class PhotoService {

    public static final EnumSet<PlayerStatus> SQUAD = EnumSet.of(PlayerStatus.ACTIVE, PlayerStatus.INJURED, PlayerStatus.SUSPENDED,
            PlayerStatus.PENDING);

    private final PlayerRepository playerRepository;
    private final UserRepository userRepository;
    private final ImageStorageService storage;
    private final PublicCacheService publicCache;
    private final AuditService auditService;

    public PhotoService(PlayerRepository playerRepository, UserRepository userRepository, ImageStorageService storage,
                        PublicCacheService publicCache, AuditService auditService) {
        this.playerRepository = playerRepository;
        this.userRepository = userRepository;
        this.storage = storage;
        this.publicCache = publicCache;
        this.auditService = auditService;
    }

    /** The squad page: players of the club (registered, pending, injured or suspended). */
    @Transactional(readOnly = true)
    public List<Player> squad(Integer clubId) {
        return playerRepository.findByClubIdAndStatusInOrderByLastNameAscFirstNameAsc(clubId, SQUAD);
    }

    /** Uploads / replaces a player's photo. Only for a player of the user's own club (else 403). */
    @Transactional
    public Player setPlayerPhoto(Integer playerId, MultipartFile file, Integer userClubId, Integer userId, String ip) {
        Player p = playerRepository.findById(playerId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.player.notFound")));
        if (userClubId == null || p.getClub() == null || !userClubId.equals(p.getClub().getId())) {
            throw new AccessDeniedException("Player " + playerId + " is not in club " + userClubId);
        }
        String old = p.getPhotoUrl();
        String url = storeNew(file, "players");
        p.setPhotoUrl(url);
        playerRepository.save(p);
        auditService.log(userId, AuditAction.UPDATE, "players", p.getId(), AuditJson.of("photo", old),
                AuditJson.of("photo", url, "player", p.getFirstName() + " " + p.getLastName()), ip);
        deleteAfterCommit(old);
        afterCommit(publicCache::evictAll);
        return p;
    }

    /** Admin: removes a player's photo with a reason. */
    @Transactional
    public Player removePlayerPhoto(Integer playerId, String reason, Integer adminId, String ip) {
        Player p = playerRepository.findById(playerId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.player.notFound")));
        String old = p.getPhotoUrl();
        if (old == null) {
            throw new BusinessRuleException(Msg.t("error.photo.none"));
        }
        p.setPhotoUrl(null);
        playerRepository.save(p);
        auditService.log(adminId, AuditAction.DELETE, "players", p.getId(), AuditJson.of("photo", old),
                AuditJson.of("photo", null, "reason", reason.trim()), ip);
        deleteAfterCommit(old);
        afterCommit(publicCache::evictAll);
        return p;
    }

    /** /profile: the user's own picture. */
    @Transactional
    public User setUserPhoto(Integer userId, MultipartFile file, String ip) {
        User u = userRepository.findById(userId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.user.notFound")));
        String old = u.getPhotoUrl();
        String url = storeNew(file, "users");
        u.setPhotoUrl(url);
        userRepository.save(u);
        auditService.log(userId, AuditAction.UPDATE, "users", u.getId(), AuditJson.of("photo", old), AuditJson.of("photo", url), ip);
        deleteAfterCommit(old);
        return u;
    }

    /** The user removes the own picture (reason null), or the admin removes it (reason required, checked by the caller). */
    @Transactional
    public User removeUserPhoto(Integer targetUserId, String reason, Integer byUserId, String ip) {
        User u = userRepository.findById(targetUserId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.user.notFound")));
        String old = u.getPhotoUrl();
        if (old == null) {
            throw new BusinessRuleException(Msg.t("error.photo.none"));
        }
        u.setPhotoUrl(null);
        userRepository.save(u);
        auditService.log(byUserId, AuditAction.DELETE, "users", u.getId(), AuditJson.of("photo", old),
                AuditJson.of("photo", null, "reason", reason == null ? "removed by the user" : reason.trim()), ip);
        deleteAfterCommit(old);
        return u;
    }

    public record PhotoLists(List<Player> players, List<User> users) {
    }

    @Transactional(readOnly = true)
    public PhotoLists withPhotos() {
        return new PhotoLists(playerRepository.findWithPhoto(), userRepository.findWithPhoto());
    }

    /** Stores the file; if the transaction then fails, the new file is deleted again. */
    private String storeNew(MultipartFile file, String folder) {
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException(Msg.t("error.upload.noFile"));
        }
        String url = storage.storeImage(file, folder);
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
        return url;
    }

    private void deleteAfterCommit(String url) {
        if (url != null) {
            afterCommit(() -> storage.deleteImage(url));
        }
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
}
