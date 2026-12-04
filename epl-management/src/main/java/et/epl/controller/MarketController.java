package et.epl.controller;

import et.epl.service.Msg;

import et.epl.service.SettingsService;
import et.epl.dto.BidForm;
import et.epl.dto.ListingForm;
import et.epl.dto.ReasonForm;
import et.epl.entity.enums.Position;
import et.epl.entity.enums.Role;
import et.epl.repository.ClubRepository;
import et.epl.repository.PublicQueries;
import et.epl.repository.TransferQueries;
import et.epl.security.CurrentUser;
import et.epl.service.BidService;
import et.epl.service.BusinessRuleException;
import et.epl.service.ListingService;
import et.epl.service.Money;
import et.epl.service.TransferService;
import et.epl.service.TransferWindowService;
import et.epl.config.AppProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Locale;

/**
 * The transfer market: market cards, listing a player, the live auction room (bids by HTTP POST),
 * the polling status endpoint, my bids and the transfer history.
 * Directors act; managers only watch (see SecurityConfig: every POST under /market needs DIRECTOR).
 */
@Controller
@RequestMapping("/market")
public class MarketController {

    private final ListingService listingService;
    private final BidService bidService;
    private final TransferService transferService;
    private final TransferWindowService windowService;
    private final TransferQueries queries;
    private final ClubRepository clubRepository;
    private final PublicQueries publicQueries;
    private final CurrentUser currentUser;
    private final AppProperties app;
    private final SettingsService settings;
    private final Clock clock;

    public MarketController(ListingService listingService, BidService bidService, TransferService transferService,
                            TransferWindowService windowService, TransferQueries queries, ClubRepository clubRepository,
                            PublicQueries publicQueries, CurrentUser currentUser, AppProperties app, SettingsService settings, Clock clock) {
        this.listingService = listingService;
        this.bidService = bidService;
        this.transferService = transferService;
        this.windowService = windowService;
        this.queries = queries;
        this.clubRepository = clubRepository;
        this.publicQueries = publicQueries;
        this.currentUser = currentUser;
        this.app = app;
        this.settings = settings;
        this.clock = clock;
    }

    // ===================================================================== market

    @GetMapping("/transfer-market")
    public String market(@RequestParam(required = false) String position, @RequestParam(required = false) Integer minAge,
                         @RequestParam(required = false) Integer maxAge, @RequestParam(required = false) BigDecimal maxPrice,
                         @RequestParam(required = false) Integer club, @RequestParam(defaultValue = "end") String sort,
                         Model model) {
        String pos = null;
        if (position != null && !position.isBlank()) {
            try {
                pos = Position.valueOf(position.trim().toUpperCase(Locale.ROOT)).name();
            } catch (IllegalArgumentException ignored) {
                // unknown position: no filter
            }
        }
        model.addAttribute("cards", listingService.market(new ListingService.MarketFilter(pos, minAge, maxAge, maxPrice, club, sort)));
        model.addAttribute("positions", Position.values());
        model.addAttribute("clubs", clubRepository.findAll(org.springframework.data.domain.Sort.by("name")));
        model.addAttribute("fPosition", pos);
        model.addAttribute("fMinAge", minAge);
        model.addAttribute("fMaxAge", maxAge);
        model.addAttribute("fMaxPrice", maxPrice);
        model.addAttribute("fClub", club);
        model.addAttribute("sort", sort);
        model.addAttribute("today", LocalDate.now(clock));
        model.addAttribute("serverTime", java.time.LocalDateTime.now(clock).toString());
        model.addAttribute("window", windowService.banner());
        model.addAttribute("myClubId", currentUser.clubId());
        if (currentUser.role() == Role.DIRECTOR) {
            model.addAttribute("listable", listingService.listablePlayers(currentUser.clubId()));
            model.addAttribute("defaultIncrement", app.market().defaultMinIncrement());
            model.addAttribute("maxDays", app.market().maxListingDays());
            if (!model.containsAttribute("listingForm")) {
                model.addAttribute("listingForm", new ListingForm());
            }
        }
        return "market/transfer-market";
    }

    @PostMapping("/listings")
    public String list(@Valid @ModelAttribute("listingForm") ListingForm form, BindingResult errors,
                       HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.formErrors(ra, "listingForm", form, errors);
            return "redirect:/market/transfer-market#listPlayer";
        }
        try {
            var l = listingService.create(currentUser.get(), form, request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.market.playerListedTheAuctionEnds", l.getEndTime().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))));
            return "redirect:/market/auction-room/" + l.getId();
        } catch (BusinessRuleException e) {
            Flash.formRuleError(ra, "listingForm", form, e.getMessage());
            return "redirect:/market/transfer-market#listPlayer";
        }
    }

    @PostMapping("/listings/{id}/cancel")
    public String cancel(@PathVariable Integer id, @Valid @ModelAttribute ReasonForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Msg.t("flash.market.cancel", Flash.firstError(errors)));
            return "redirect:/market/my-bids";
        }
        try {
            listingService.cancel(currentUser.get(), id, form.getReason(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.market.auctionCancelled", id));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/market/my-bids";
    }

    // ===================================================================== auction room

    @GetMapping("/auction-room/{id}")
    public String auction(@PathVariable Integer id, Model model) {
        model.addAttribute("a", listingService.auction(id, currentUser.get()));
        model.addAttribute("myClubId", currentUser.clubId());
        model.addAttribute("isDirector", currentUser.role() == Role.DIRECTOR);
        if (!model.containsAttribute("bidForm")) {
            model.addAttribute("bidForm", new BidForm());
        }
        return "market/auction-room";
    }

    /** A bid is a normal POST (validation + CSRF); the WebSocket only pushes the result to everyone. */
    @PostMapping("/auction-room/{id}/bid")
    public String bid(@PathVariable Integer id, @Valid @ModelAttribute("bidForm") BidForm form, BindingResult errors,
                      HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            Flash.error(ra, Flash.firstError(errors));
            return "redirect:/market/auction-room/" + id;
        }
        try {
            BidService.BidResult r = bidService.place(currentUser.get(), id, form.getAmount(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.market.yourBidOfIsThe", Money.format(r.amount()), (r.extended() ? " The auction was extended by " + app.market().extendMinutes() + " minutes (late bid)." : "")));
        } catch (BusinessRuleException e) {
            Flash.error(ra, e.getMessage());
        }
        return "redirect:/market/auction-room/" + id;
    }

    /** Polling fallback (every 10 s) when the WebSocket cannot connect. */
    @GetMapping("/auction/{id}/status")
    @ResponseBody
    public ListingService.AuctionStatus status(@PathVariable Integer id) {
        return listingService.status(id);
    }

    // ===================================================================== my bids

    @GetMapping("/my-bids")
    public String myBids(Model model) {
        Integer clubId = currentUser.clubId();
        model.addAttribute("bids", queries.myBids(clubId));
        model.addAttribute("listings", queries.ownListings(clubId));
        model.addAttribute("transfers", transferService.allForClub(clubId));
        model.addAttribute("clubName", clubRepository.findById(clubId).map(c -> c.getName()).orElse(""));
        model.addAttribute("myClubId", clubId);
        model.addAttribute("window", windowService.banner());
        if (currentUser.role() == Role.DIRECTOR) {
            model.addAttribute("funds", queries.funds(clubId, null, null));
        }
        return "market/my-bids";
    }

    // ===================================================================== history

    @GetMapping("/transfer-history")
    public String history(@RequestParam(required = false) String season, @RequestParam(required = false) Integer club,
                          Model model) {
        boolean validSeason = season != null && SettingsService.isSeason(season);
        var rows = queries.history(validSeason ? settings.startOf(season) : null, validSeason ? settings.endExclusiveOf(season) : null, club);
        model.addAttribute("rows", rows);
        model.addAttribute("seasons", publicQueries.seasons());
        model.addAttribute("clubs", clubRepository.findAll(org.springframework.data.domain.Sort.by("name")));
        model.addAttribute("season", validSeason ? season : null);
        model.addAttribute("club", club);
        // managers see the same list without the agents' commission
        model.addAttribute("showCommission", currentUser.role() != Role.MANAGER);
        model.addAttribute("totalFees", rows.stream().map(TransferQueries.HistoryRow::fee).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("totalCommission", rows.stream().map(r -> r.commission() == null ? BigDecimal.ZERO : r.commission())
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("zeroFee", rows.stream().filter(r -> r.fee().signum() == 0).count());
        return "market/transfer-history";
    }
}
