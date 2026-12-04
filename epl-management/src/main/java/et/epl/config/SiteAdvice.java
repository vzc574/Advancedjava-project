package et.epl.config;

import et.epl.service.SettingsService;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Adds "site" to every page model: the name, logo, favicon, footer and contact data from admin/settings.
 * Used by the header, the footer and every page title: ${site.appName}.
 */
@ControllerAdvice
public class SiteAdvice {

    private final SettingsService settings;

    public SiteAdvice(SettingsService settings) {
        this.settings = settings;
    }

    public record SiteInfo(String appName, String leagueName, String shortName, String logoUrl, String faviconUrl,
                           String footerText, String contactEmail, String contactPhone, String season) {
    }

    @ModelAttribute("site")
    public SiteInfo site() {
        return new SiteInfo(settings.appName(), settings.leagueName(), settings.get(SettingsService.LEAGUE_SHORT_NAME),
                settings.get(SettingsService.LEAGUE_LOGO_URL), settings.get(SettingsService.FAVICON_URL),
                settings.get(SettingsService.FOOTER_TEXT), settings.get(SettingsService.CONTACT_EMAIL),
                settings.get(SettingsService.CONTACT_PHONE), settings.currentSeason());
    }
}
