package et.epl.service;

import et.epl.config.AppProperties;
import et.epl.dto.LicenceForm;
import et.epl.entity.Club;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.repository.ClubRepository;
import et.epl.repository.OversightQueries;
import et.epl.service.alert.Alert;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Club licensing. The automatic checks are shown as a tick or a cross; the admin decides the status (note required).
 * Failing checks give a WARNING, they do not block the decision.
 */
@Service
public class LicensingService {

    private final ClubRepository clubRepository;
    private final OversightQueries queries;
    private final AlertService alertService;
    private final AuditService auditService;
    private final AppProperties app;
    private final SettingsService settings;
    private final Clock clock;
    private final et.epl.service.medical.MedicalService medicalService;
    private final et.epl.service.academy.AcademyService academyService;

    public LicensingService(ClubRepository clubRepository, OversightQueries queries, AlertService alertService,
                            AuditService auditService, AppProperties app, SettingsService settings, Clock clock,
                            et.epl.service.medical.MedicalService medicalService,
                            et.epl.service.academy.AcademyService academyService) {
        this.medicalService = medicalService;
        this.academyService = academyService;
        this.clubRepository = clubRepository;
        this.queries = queries;
        this.alertService = alertService;
        this.auditService = auditService;
        this.app = app;
        this.settings = settings;
        this.clock = clock;
    }

    public record Check(String label, boolean ok, String detail) {
    }

    @Transactional(readOnly = true)
    public List<Check> checks(Integer clubId) {
        Club club = clubRepository.findById(clubId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.licensing.clubNotFound")));
        LocalDate today = LocalDate.now(clock);
        String season = settings.currentSeason();
        List<Check> checks = new ArrayList<>();

        checks.add(new Check("Stadium assigned", club.getStadium() != null,
                club.getStadium() == null ? "No home stadium" : club.getStadium().getName()));

        long players = queries.playersWithActiveContract(clubId);
        int min = app.licence().minPlayers();
        checks.add(new Check("At least " + min + " players with ACTIVE contracts", players >= min, players + " players"));

        long unpaid = queries.playersUnpaid(clubId, 2);
        checks.add(new Check("No players unpaid 2+ months", unpaid == 0, unpaid == 0 ? "None" : unpaid + " player(s)"));

        List<String> planned = queries.budgetCategoriesPlanned(clubId, season);
        List<String> missing = java.util.Arrays.stream(ExpenseCategory.requestable()).map(Enum::name).filter(c -> !planned.contains(c)).toList();
        checks.add(new Check("Season budget " + season + " entered (all categories)", missing.isEmpty(),
                missing.isEmpty() ? "All " + ExpenseCategory.requestable().length + " categories" : "Missing: " + String.join(", ", missing)));

        int days = app.licence().complaintDays();
        long complaints = queries.openComplaintsOlderThan(clubId, LocalDateTime.now(clock).minusDays(days));
        checks.add(new Check("No unresolved complaints older than " + days + " days", complaints == 0,
                complaints == 0 ? "None" : complaints + " complaint(s)"));

        int alertDays = app.licence().alertOverdueDays();
        List<Alert> overdue = alertService.overdueHighUnreviewed(clubId, today, alertDays);
        checks.add(new Check("No HIGH government alerts unreviewed for more than " + alertDays + " days", overdue.isEmpty(),
                overdue.isEmpty() ? "None" : overdue.size() + " alert(s), e.g. " + overdue.get(0).title()));
        // Stage 16B: share of the squad with a valid pre-season checkup (counts only, no medical details)
        int minPercent = settings.medicalCheckupMinPercent();
        var share = medicalService.checkupShare(clubId);
        checks.add(new Check("At least " + minPercent + "% of the squad with a valid pre-season checkup",
                share.percent() >= minPercent, share.valid() + " of " + share.squad() + " players (" + share.percent() + "%)"));
        // Stage 17A: academy teams of the current season
        int minTeams = settings.academyMinTeams();
        long teams = academyService.teamsThisSeason(clubId);
        checks.add(new Check("At least " + minTeams + " academy teams in season " + season, teams >= minTeams, teams + " team(s)"));
        return checks;
    }

    /** Sets the licence status with a note. Returns the failing checks (the controller shows them as a warning). */
    @Transactional
    public List<Check> setLicence(Integer clubId, LicenceForm form, Integer adminId, String ip) {
        Club club = clubRepository.findById(clubId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.licensing.clubNotFound")));
        List<Check> failing = checks(clubId).stream().filter(c -> !c.ok()).toList();
        String old = AuditJson.of("licenceStatus", club.getLicenceStatus(), "note", club.getLicenceNote());
        club.setLicenceStatus(form.getStatus());
        club.setLicenceNote(form.getNote().trim());
        club.setLicenceUpdatedAt(LocalDateTime.now(clock));
        clubRepository.save(club);
        auditService.log(adminId, AuditAction.UPDATE, "clubs", club.getId(), old,
                AuditJson.of("licenceStatus", form.getStatus(), "note", club.getLicenceNote(), "failedChecks", failing.size()), ip);
        return failing;
    }
}
