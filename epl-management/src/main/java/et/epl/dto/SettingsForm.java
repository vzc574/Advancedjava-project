package et.epl.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** admin/settings. Logo and favicon come as separate file parts; removeLogo / removeFavicon clear them. */
@Getter
@Setter
public class SettingsForm {

    @NotBlank(message = "{validation.settings.appName}")
    @Size(max = 60, message = "{validation.size.max}")
    private String appName;

    @NotBlank(message = "{validation.settings.leagueName}")
    @Size(max = 120, message = "{validation.size.max}")
    private String leagueName;

    @Size(max = 20, message = "{validation.size.max}")
    private String leagueShortName;

    @Size(max = 300, message = "{validation.size.max}")
    private String footerText;

    @Email(message = "{validation.email}")
    @Size(max = 120, message = "{validation.size.max}")
    private String contactEmail;

    @Pattern(regexp = "^$|^[+0-9 ()-]{6,30}$", message = "{validation.phone}")
    private String contactPhone;

    @NotBlank(message = "{validation.season.required}")
    @Pattern(regexp = "\\d{4}/\\d{2}", message = "{validation.season.format}")
    private String currentSeason;

    @NotNull(message = "{validation.date.required}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate seasonStart;

    @NotNull(message = "{validation.date.required}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate seasonEnd;

    /** Stage 13: minimum appearances for the best-rating table of /stats. */
    @jakarta.validation.constraints.NotNull(message = "{validation.required}")
    @jakarta.validation.constraints.Min(value = 1, message = "{validation.settings.minAppearances}")
    @jakarta.validation.constraints.Max(value = 38, message = "{validation.settings.minAppearances}")
    private Integer statsMinAppearances;

    /** Stage 15A: anti-scalping limits of the ticket sale (empty = keep the current value). */
    @jakarta.validation.constraints.Min(value = 1, message = "{validation.settings.ticketPerOrder}")
    @jakarta.validation.constraints.Max(value = 20, message = "{validation.settings.ticketPerOrder}")
    private Integer ticketMaxPerOrder;

    @jakarta.validation.constraints.Min(value = 1, message = "{validation.settings.ticketPerPhone}")
    @jakarta.validation.constraints.Max(value = 50, message = "{validation.settings.ticketPerPhone}")
    private Integer ticketMaxPerPhone;

    private boolean removeLogo;

    private boolean removeFavicon;
}
