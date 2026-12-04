package et.epl.service;

import et.epl.dto.ClubForm;
import et.epl.dto.StadiumForm;
import et.epl.entity.Club;
import et.epl.entity.Stadium;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.PlayerStatus;
import et.epl.repository.ClubRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.StadiumRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/** admin/clubs: create and edit clubs (unique name, logo). A club is never deleted (no DELETE grant either). */
@Service
public class ClubAdminService {

    private final ClubRepository clubRepository;
    private final StadiumRepository stadiumRepository;
    private final PlayerRepository playerRepository;
    private final ImageStorageService storage;
    private final PublicCacheService publicCache;
    private final AuditService auditService;

    public ClubAdminService(ClubRepository clubRepository, StadiumRepository stadiumRepository,
                            PlayerRepository playerRepository, ImageStorageService storage, PublicCacheService publicCache,
                            AuditService auditService) {
        this.clubRepository = clubRepository;
        this.stadiumRepository = stadiumRepository;
        this.playerRepository = playerRepository;
        this.storage = storage;
        this.publicCache = publicCache;
        this.auditService = auditService;
    }

    public record ClubRow(Club club, long players) {
    }

    @Transactional(readOnly = true)
    public List<ClubRow> rows() {
        // squad sizes of all clubs in ONE query (was one count query per club)
        java.util.Map<Integer, Long> squad = new java.util.HashMap<>();
        for (Object[] r : playerRepository.countPerClub(EnumSet.of(PlayerStatus.ACTIVE, PlayerStatus.INJURED, PlayerStatus.SUSPENDED))) {
            squad.put((Integer) r[0], (Long) r[1]);
        }
        List<ClubRow> rows = new ArrayList<>();
        for (Club c : clubRepository.findAllWithStadium()) {
            rows.add(new ClubRow(c, squad.getOrDefault(c.getId(), 0L)));
        }
        return rows;
    }

    @Transactional(readOnly = true)
    public ClubForm form(Integer clubId) {
        Club c = club(clubId);
        ClubForm f = new ClubForm();
        f.setId(c.getId());
        f.setName(c.getName());
        f.setCity(c.getCity());
        f.setStadiumId(c.getStadium() == null ? null : c.getStadium().getId());
        f.setPresident(c.getPresident());
        f.setFoundedYear(c.getFoundedYear());
        return f;
    }

    @Transactional
    public Club save(ClubForm form, MultipartFile logo, Integer adminId, String ip) {
        String name = form.getName().trim();
        boolean create = form.getId() == null;
        if (create ? clubRepository.existsByNameIgnoreCase(name) : clubRepository.existsByNameIgnoreCaseAndIdNot(name, form.getId())) {
            throw new BusinessRuleException(Msg.t("error.clubAdmin.anotherClubIsAlreadyCalled", name));
        }
        Club c = create ? new Club() : club(form.getId());
        String old = create ? null : snapshot(c);
        c.setName(name);
        c.setCity(form.getCity().trim());
        c.setStadium(form.getStadiumId() == null ? null : stadiumRepository.findById(form.getStadiumId())
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.clubAdmin.stadiumNotFound"))));
        c.setPresident(blank(form.getPresident()));
        c.setFoundedYear(form.getFoundedYear());
        if (logo != null && !logo.isEmpty()) {
            c.setLogoUrl(c.getLogoUrl() == null ? storage.storeImage(logo, "clubs") : storage.replaceImage(logo, "clubs", c.getLogoUrl()));
        }
        clubRepository.save(c);
        auditService.log(adminId, create ? AuditAction.CREATE : AuditAction.UPDATE, "clubs", c.getId(), old, snapshot(c), ip);
        publicCache.evictAll();
        return c;
    }

    // ===================================================================== stadiums

    @Transactional(readOnly = true)
    public List<Stadium> stadiums() {
        return stadiumRepository.findAllByOrderByNameAsc();
    }

    @Transactional(readOnly = true)
    public StadiumForm stadiumForm(Integer id) {
        Stadium s = stadiumRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.clubAdmin.stadiumNotFound")));
        StadiumForm f = new StadiumForm();
        f.setId(s.getId());
        f.setName(s.getName());
        f.setCity(s.getCity());
        f.setOwnerName(s.getOwnerName());
        f.setCapacity(s.getCapacity());
        f.setRentalFee(s.getRentalFee());
        f.setRevenueSharePercent(s.getRevenueSharePercent());
        return f;
    }

    @Transactional
    public Stadium saveStadium(StadiumForm form, MultipartFile photo, Integer adminId, String ip) {
        String name = form.getName().trim();
        boolean create = form.getId() == null;
        if (create ? stadiumRepository.existsByNameIgnoreCase(name) : stadiumRepository.existsByNameIgnoreCaseAndIdNot(name, form.getId())) {
            throw new BusinessRuleException(Msg.t("error.clubAdmin.anotherStadiumIsAlreadyCalled", name));
        }
        Stadium s = create ? new Stadium() : stadiumRepository.findById(form.getId())
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.clubAdmin.stadiumNotFound")));
        String old = create ? null : AuditJson.of("name", s.getName(), "city", s.getCity(), "owner", s.getOwnerName(),
                "capacity", s.getCapacity(), "rentalFee", s.getRentalFee(), "revenueShare", s.getRevenueSharePercent());
        s.setName(name);
        s.setCity(form.getCity().trim());
        s.setOwnerName(blank(form.getOwnerName()));
        s.setCapacity(form.getCapacity());
        s.setRentalFee(form.getRentalFee());
        s.setRevenueSharePercent(form.getRevenueSharePercent());
        if (photo != null && !photo.isEmpty()) {
            s.setPhotoUrl(s.getPhotoUrl() == null ? storage.storeImage(photo, "stadiums") : storage.replaceImage(photo, "stadiums", s.getPhotoUrl()));
        }
        stadiumRepository.save(s);
        auditService.log(adminId, create ? AuditAction.CREATE : AuditAction.UPDATE, "stadiums", s.getId(), old,
                AuditJson.of("name", s.getName(), "city", s.getCity(), "owner", s.getOwnerName(), "capacity", s.getCapacity(),
                        "rentalFee", s.getRentalFee(), "revenueShare", s.getRevenueSharePercent()), ip);
        publicCache.evictAll();
        return s;
    }

    private Club club(Integer id) {
        return clubRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.clubAdmin.clubNotFound")));
    }

    private static String snapshot(Club c) {
        return AuditJson.of("name", c.getName(), "city", c.getCity(), "stadium", c.getStadium() == null ? null : c.getStadium().getName(),
                "president", c.getPresident(), "foundedYear", c.getFoundedYear(), "logo", c.getLogoUrl());
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
