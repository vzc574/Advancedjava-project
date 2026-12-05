package et.epl.controller;

import et.epl.dto.SettingsForm;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.ImageStorageService;
import et.epl.service.Msg;
import et.epl.service.SettingsService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** admin/settings: league name, logo, favicon, footer, contact data and the season (SettingsService, audited). */
@Controller
@RequestMapping("/admin/settings")
public class AdminSettingsController {

    static final long BRANDING_MAX_BYTES = 1024L * 1024;   // 1 MB for the logo and the favicon

    private final SettingsService settings;
    private final ImageStorageService storage;
    private final CurrentUser currentUser;

    public AdminSettingsController(SettingsService settings, ImageStorageService storage, CurrentUser currentUser) {
        this.settings = settings;
        this.storage = storage;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String page(Model model) {
        if (!model.containsAttribute("settingsForm")) {
            SettingsForm f = new SettingsForm();
            f.setAppName(settings.appName());
            f.setLeagueName(settings.leagueName());
            f.setLeagueShortName(settings.get(SettingsService.LEAGUE_SHORT_NAME));
            f.setFooterText(settings.get(SettingsService.FOOTER_TEXT));
            f.setContactEmail(settings.get(SettingsService.CONTACT_EMAIL));
            f.setContactPhone(settings.get(SettingsService.CONTACT_PHONE));
            f.setCurrentSeason(settings.currentSeason());
            f.setSeasonStart(settings.seasonStart());
            f.setSeasonEnd(settings.seasonEnd());
            f.setStatsMinAppearances(settings.statsMinAppearances());
            f.setTicketMaxPerOrder(settings.ticketMaxPerOrder());
            f.setTicketMaxPerPhone(settings.ticketMaxPerPhone());
            model.addAttribute("settingsForm", f);
        }
        model.addAttribute("logoUrl", settings.get(SettingsService.LEAGUE_LOGO_URL));
        model.addAttribute("faviconUrl", settings.get(SettingsService.FAVICON_URL));
        return "admin/settings";
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("settingsForm") SettingsForm form, BindingResult errors,
                       @RequestParam(value = "logo", required = false) MultipartFile logo,
                       @RequestParam(value = "favicon", required = false) MultipartFile favicon,
                       HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "settingsForm", form, errors);
            return "redirect:/admin/settings";
        }
        String oldLogo = settings.get(SettingsService.LEAGUE_LOGO_URL);
        String oldFavicon = settings.get(SettingsService.FAVICON_URL);
        String newLogo = null;
        String newFavicon = null;
        try {
            Map<String, String> v = new LinkedHashMap<>();
            v.put(SettingsService.APP_NAME, form.getAppName());
            v.put(SettingsService.LEAGUE_NAME, form.getLeagueName());
            v.put(SettingsService.LEAGUE_SHORT_NAME, form.getLeagueShortName());
            v.put(SettingsService.FOOTER_TEXT, form.getFooterText());
            v.put(SettingsService.CONTACT_EMAIL, form.getContactEmail());
            v.put(SettingsService.CONTACT_PHONE, form.getContactPhone());
            v.put(SettingsService.CURRENT_SEASON, form.getCurrentSeason());
            v.put(SettingsService.SEASON_START, iso(form.getSeasonStart()));
            v.put(SettingsService.SEASON_END, iso(form.getSeasonEnd()));
            v.put(SettingsService.STATS_MIN_APPEARANCES, String.valueOf(form.getStatsMinAppearances()));
            if (form.getTicketMaxPerOrder() != null) {
                v.put(SettingsService.TICKET_MAX_PER_ORDER, String.valueOf(form.getTicketMaxPerOrder()));
            }
            if (form.getTicketMaxPerPhone() != null) {
                v.put(SettingsService.TICKET_MAX_PER_PHONE, String.valueOf(form.getTicketMaxPerPhone()));
            }
            if (logo != null && !logo.isEmpty()) {
                newLogo = storage.storeImage(logo, "branding", BRANDING_MAX_BYTES);
                v.put(SettingsService.LEAGUE_LOGO_URL, newLogo);
            } else if (form.isRemoveLogo()) {
                v.put(SettingsService.LEAGUE_LOGO_URL, null);
            }
            if (favicon != null && !favicon.isEmpty()) {
                newFavicon = storage.storeImage(favicon, "branding", BRANDING_MAX_BYTES);
                v.put(SettingsService.FAVICON_URL, newFavicon);
            } else if (form.isRemoveFavicon()) {
                v.put(SettingsService.FAVICON_URL, null);
            }
            List<String> changed = settings.save(v, currentUser.id(), request.getRemoteAddr());
            // the old files are deleted only after the new values are saved
            if (v.containsKey(SettingsService.LEAGUE_LOGO_URL) && changed.contains(SettingsService.LEAGUE_LOGO_URL)) {
                storage.deleteImage(oldLogo);
            }
            if (v.containsKey(SettingsService.FAVICON_URL) && changed.contains(SettingsService.FAVICON_URL)) {
                storage.deleteImage(oldFavicon);
            }
            Flash.success(ra, changed.isEmpty() ? Msg.t("settings.flash.unchanged") : Msg.t("settings.flash.saved", changed.size()));
        } catch (BusinessRuleException e) {
            storage.deleteImage(newLogo);       // nothing was saved: do not keep the uploaded files
            storage.deleteImage(newFavicon);
            Flash.formRuleError(ra, "settingsForm", form, e.getMessage());
        }
        return "redirect:/admin/settings";
    }

    private static String iso(LocalDate d) {
        return d == null ? null : d.toString();
    }
}
