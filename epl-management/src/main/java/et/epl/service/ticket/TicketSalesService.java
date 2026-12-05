package et.epl.service.ticket;

import et.epl.dto.ExpenseRequestForm;
import et.epl.dto.IncomeForm;
import et.epl.dto.TicketCategoryForm;
import et.epl.entity.Expense;
import et.epl.entity.Fixture;
import et.epl.entity.Income;
import et.epl.entity.TicketCategory;
import et.epl.entity.TicketOrder;
import et.epl.entity.TicketSettlement;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.FixtureStatus;
import et.epl.entity.enums.IncomeSource;
import et.epl.entity.enums.PaymentMethod;
import et.epl.entity.enums.TicketOrderStatus;
import et.epl.repository.FixtureRepository;
import et.epl.repository.TicketCategoryRepository;
import et.epl.repository.TicketOrderRepository;
import et.epl.repository.TicketRepository;
import et.epl.repository.TicketSettlementRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import et.epl.service.AuditJson;
import et.epl.service.AuditService;
import et.epl.service.BusinessRuleException;
import et.epl.service.ExpenseService;
import et.epl.service.IncomeService;
import et.epl.service.Msg;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Stage 15A, the club side of the ticketing (page director/ticketing): categories of the club's HOME fixtures, opening and
 * closing the sale, the live sales view, manual payment confirmation, the settlement after the match and the refund list
 * of a postponed fixture. Every method checks that the fixture is a home fixture of the caller's club.
 */
@Service
public class TicketSalesService {

    /** Reference of the TICKETS income of a settlement; the alert TICKET_INCOME_MISMATCH looks for it. */
    public static String incomeReference(Integer fixtureId) {
        return "TKT-FX-" + fixtureId;
    }

    private final FixtureRepository fixtureRepository;
    private final TicketCategoryRepository categoryRepository;
    private final TicketOrderRepository orderRepository;
    private final TicketRepository ticketRepository;
    private final TicketSettlementRepository settlementRepository;
    private final UserRepository userRepository;
    private final IncomeService incomeService;
    private final ExpenseService expenseService;
    private final AuditService auditService;
    private final Clock clock;

    public TicketSalesService(FixtureRepository fixtureRepository, TicketCategoryRepository categoryRepository,
                              TicketOrderRepository orderRepository, TicketRepository ticketRepository,
                              TicketSettlementRepository settlementRepository, UserRepository userRepository,
                              IncomeService incomeService, ExpenseService expenseService, AuditService auditService,
                              Clock clock) {
        this.fixtureRepository = fixtureRepository;
        this.categoryRepository = categoryRepository;
        this.orderRepository = orderRepository;
        this.ticketRepository = ticketRepository;
        this.settlementRepository = settlementRepository;
        this.userRepository = userRepository;
        this.incomeService = incomeService;
        this.expenseService = expenseService;
        this.auditService = auditService;
        this.clock = clock;
    }

    // ===================================================================== list and live view

    /** One row of the fixture list. */
    public record FixtureRow(Fixture fixture, int capacity, int sold, boolean settled) {
        public boolean isUpcoming() {
            return fixture.getStatus() == FixtureStatus.SCHEDULED;
        }
    }

    /** Home fixtures of the club from 60 days ago on (played ones are needed for the settlement). */
    @Transactional(readOnly = true)
    public List<FixtureRow> homeFixtures(Integer clubId) {
        List<Fixture> fixtures = fixtureRepository.findHomeFrom(clubId, LocalDate.now(clock).minusDays(60).atStartOfDay());
        if (fixtures.isEmpty()) {
            return List.of();
        }
        List<Integer> ids = fixtures.stream().map(Fixture::getId).toList();
        Map<Integer, List<TicketCategory>> cats = categoryRepository.findByFixtureIdInOrderByPriceDesc(ids).stream()
                .collect(Collectors.groupingBy(c -> c.getFixture().getId()));
        Map<Integer, TicketSettlement> settled = settlementRepository.findByFixtureIdIn(ids).stream()
                .collect(Collectors.toMap(s -> s.getFixture().getId(), Function.identity()));
        return fixtures.stream().map(f -> {
            List<TicketCategory> c = cats.getOrDefault(f.getId(), List.of());
            return new FixtureRow(f, c.stream().mapToInt(TicketCategory::getCapacity).sum(),
                    c.stream().mapToInt(TicketCategory::getSold).sum(), settled.containsKey(f.getId()));
        }).toList();
    }

    /** A category with its scanned count. */
    public record CategoryLine(TicketCategory category, long scanned) {
    }

    /** Everything of director/ticketing/{fixtureId}. Pending orders show no name and only a masked phone. */
    public record FixtureSales(Fixture fixture, int stadiumCapacity, List<CategoryLine> categories, int capacity, int sold,
                               long paidSeats, BigDecimal revenue, long scanned, List<TicketOrder> pending,
                               List<TicketOrder> refunds, TicketSettlement settlement, boolean canEdit, boolean canSettle,
                               BigDecimal sharePercent) {
        public String masked(TicketOrder o) {
            return PhoneNumbers.masked(o.getBuyerPhone());
        }
    }

    @Transactional(readOnly = true)
    public FixtureSales fixtureSales(Integer clubId, Integer fixtureId) {
        Fixture f = homeFixture(clubId, fixtureId, false);
        List<TicketCategory> cats = categoryRepository.findByFixtureIdOrderByPriceDesc(fixtureId);
        List<CategoryLine> lines = cats.stream()
                .map(c -> new CategoryLine(c, ticketRepository.scannedCount(fixtureId, c.getId()))).toList();
        List<TicketOrder> pending = orderRepository.findByFixtureAndStatus(fixtureId, EnumSet.of(TicketOrderStatus.PENDING_PAYMENT));
        List<TicketOrder> refunds = orderRepository.findByFixtureAndStatus(fixtureId, EnumSet.of(TicketOrderStatus.REFUNDED));
        TicketSettlement settlement = settlementRepository.findByFixtureId(fixtureId).orElse(null);
        boolean canEdit = f.getStatus() == FixtureStatus.SCHEDULED && f.getMatchDate().isAfter(LocalDateTime.now(clock));
        boolean canSettle = f.getStatus() == FixtureStatus.PLAYED && settlement == null;
        return new FixtureSales(f, stadiumCapacity(f), lines, cats.stream().mapToInt(TicketCategory::getCapacity).sum(),
                cats.stream().mapToInt(TicketCategory::getSold).sum(), orderRepository.paidSeats(fixtureId),
                orderRepository.paidTotal(fixtureId), ticketRepository.scannedCount(fixtureId), pending, refunds, settlement,
                canEdit, canSettle, sharePercent(f));
    }

    // ===================================================================== categories

    @Transactional
    public TicketCategory addCategory(Integer clubId, Integer fixtureId, TicketCategoryForm form, Integer userId, String ip) {
        Fixture f = homeFixture(clubId, fixtureId, true);
        requireEditable(f);
        String name = form.getName().trim();
        if (categoryRepository.existsByFixtureIdAndNameIgnoreCase(fixtureId, name)) {
            throw new BusinessRuleException(Msg.t("error.ticket.categoryNameUsed", name));
        }
        checkStadium(f, categoryRepository.totalCapacity(fixtureId) + form.getCapacity());
        TicketCategory c = new TicketCategory();
        c.setFixture(f);
        c.setName(name);
        c.setPrice(form.getPrice());
        c.setCapacity(form.getCapacity());
        categoryRepository.saveAndFlush(c);
        auditService.log(userId, AuditAction.CREATE, "ticket_categories", c.getId(), null,
                AuditJson.of("fixtureId", fixtureId, "name", name, "price", c.getPrice(), "capacity", c.getCapacity()), ip);
        return c;
    }

    /** New price and seats; the seats cannot go below what is already sold. */
    @Transactional
    public void updateCategory(Integer clubId, Integer fixtureId, Integer categoryId, TicketCategoryForm form,
                               Integer userId, String ip) {
        Fixture f = homeFixture(clubId, fixtureId, true);
        requireEditable(f);
        TicketCategory c = category(fixtureId, categoryId);
        int sold = soldNow(c);
        if (form.getCapacity() < sold) {
            throw new BusinessRuleException(Msg.t("error.ticket.capacityBelowSold", sold));
        }
        String name = form.getName().trim();
        if (!name.equalsIgnoreCase(c.getName()) && categoryRepository.existsByFixtureIdAndNameIgnoreCase(fixtureId, name)) {
            throw new BusinessRuleException(Msg.t("error.ticket.categoryNameUsed", name));
        }
        checkStadium(f, categoryRepository.totalCapacity(fixtureId) - c.getCapacity() + form.getCapacity());
        String old = AuditJson.of("name", c.getName(), "price", c.getPrice(), "capacity", c.getCapacity());
        c.setName(name);
        c.setPrice(form.getPrice());
        c.setCapacity(form.getCapacity());
        categoryRepository.saveAndFlush(c);
        auditService.log(userId, AuditAction.UPDATE, "ticket_categories", c.getId(), old,
                AuditJson.of("name", name, "price", c.getPrice(), "capacity", c.getCapacity()), ip);
    }

    /** Only a category nobody has ordered from can be removed. */
    @Transactional
    public void deleteCategory(Integer clubId, Integer fixtureId, Integer categoryId, Integer userId, String ip) {
        Fixture f = homeFixture(clubId, fixtureId, true);
        requireEditable(f);
        TicketCategory c = category(fixtureId, categoryId);
        boolean ordered = orderRepository.findByFixture(fixtureId).stream()
                .anyMatch(o -> o.getCategory().getId().equals(categoryId));
        if (ordered || soldNow(c) > 0) {
            throw new BusinessRuleException(Msg.t("error.ticket.categoryHasOrders"));
        }
        categoryRepository.delete(c);
        auditService.log(userId, AuditAction.DELETE, "ticket_categories", categoryId,
                AuditJson.of("fixtureId", fixtureId, "name", c.getName(), "price", c.getPrice(), "capacity", c.getCapacity()),
                null, ip);
    }

    // ===================================================================== open / close

    @Transactional
    public void setSalesOpen(Integer clubId, Integer fixtureId, boolean open, Integer userId, String ip) {
        Fixture f = homeFixture(clubId, fixtureId, true);
        if (open) {
            requireEditable(f);
            if (categoryRepository.findByFixtureIdOrderByPriceDesc(fixtureId).isEmpty()) {
                throw new BusinessRuleException(Msg.t("error.ticket.noCategories"));
            }
        }
        boolean was = Boolean.TRUE.equals(f.getTicketSalesOpen());
        if (was == open) {
            return;
        }
        f.setTicketSalesOpen(open);
        fixtureRepository.save(f);
        auditService.log(userId, AuditAction.UPDATE, "fixtures", fixtureId, AuditJson.of("ticketSalesOpen", was),
                AuditJson.of("ticketSalesOpen", open), ip);
    }

    // ===================================================================== settlement

    /** What a settlement creates (for the flash message and the tests). */
    public record SettlementResult(TicketSettlement settlement, Income income, Expense stadiumExpense) {
    }

    /**
     * After the fixture is PLAYED, once per fixture, in ONE transaction:
     * gross = total of the PAID orders; stadium share = gross x stadiums.revenue_share_percent / 100 (2 decimals, half up);
     * net = gross - share. Creates the TICKETS income (gross), a PENDING STADIUM expense (share) for approval, the
     * ticket_settlements row, and sets fixtures.attendance to the scanned tickets.
     */
    @Transactional
    public SettlementResult settle(UserPrincipal director, Integer fixtureId, String ip) {
        Fixture f = homeFixture(director.getClubId(), fixtureId, true);   // row lock: a double click waits, then fails below
        if (f.getStatus() != FixtureStatus.PLAYED) {
            throw new BusinessRuleException(Msg.t("error.ticket.notPlayed"));
        }
        if (settlementRepository.existsByFixtureId(fixtureId)) {
            throw new BusinessRuleException(Msg.t("error.ticket.alreadySettled"));
        }
        BigDecimal gross = orderRepository.paidTotal(fixtureId).setScale(2, RoundingMode.HALF_UP);
        BigDecimal percent = sharePercent(f);
        BigDecimal share = gross.multiply(percent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal net = gross.subtract(share);
        long sold = orderRepository.paidSeats(fixtureId);
        long scanned = ticketRepository.scannedCount(fixtureId);
        String match = f.getHomeClub().getName() + " - " + f.getAwayClub().getName() + " " + f.getMatchDate().toLocalDate();

        Income income = null;
        if (gross.signum() > 0) {
            IncomeForm in = new IncomeForm();
            in.setSource(IncomeSource.TICKETS);
            in.setAmount(gross);
            in.setDate(LocalDate.now(clock));
            in.setReference(incomeReference(fixtureId));
            in.setDescription(cut("Ticket sales " + match + " (" + sold + " tickets)", 255));
            income = incomeService.record(director.getClubId(), director.getId(), in, ip);
        }
        Expense expense = null;
        if (share.signum() > 0) {
            ExpenseRequestForm ex = new ExpenseRequestForm();
            ex.setCategory(ExpenseCategory.STADIUM);
            ex.setAmount(share);
            ex.setPaymentMethod(PaymentMethod.BANK);
            ex.setDescription(cut("Stadium share " + percent.stripTrailingZeros().toPlainString() + "% of ticket revenue "
                    + match + (f.getStadium() == null ? "" : ", " + f.getStadium().getName()), 255));
            expense = expenseService.request(director, ex, ip);
        }

        TicketSettlement s = new TicketSettlement();
        s.setFixture(f);
        s.setGrossAmount(gross);
        s.setStadiumShare(share);
        s.setNetAmount(net);
        s.setTicketsSold((int) sold);
        s.setTicketsScanned((int) scanned);
        s.setIncome(income);
        s.setSettledBy(userRepository.getReferenceById(director.getId()));
        s.setSettledAt(LocalDateTime.now(clock).withNano(0));
        settlementRepository.saveAndFlush(s);

        Integer oldAttendance = f.getAttendance();
        f.setAttendance((int) scanned);
        fixtureRepository.save(f);

        auditService.log(director.getId(), AuditAction.CREATE, "ticket_settlements", s.getId(), null,
                AuditJson.of("fixtureId", fixtureId, "gross", gross, "stadiumShare", share, "net", net, "sold", sold,
                        "scanned", scanned, "incomeId", income == null ? null : income.getId(),
                        "expenseId", expense == null ? null : expense.getId(), "attendanceBefore", oldAttendance), ip);
        return new SettlementResult(s, income, expense);
    }

    // ===================================================================== helpers

    /** The fixture if it is a HOME fixture of the club, else 403 (another club) / error (unknown). */
    private Fixture homeFixture(Integer clubId, Integer fixtureId, boolean lock) {
        Fixture f = (lock ? fixtureRepository.findByIdForUpdate(fixtureId) : fixtureRepository.findFull(fixtureId))
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.fixture.fixtureNotFound")));
        if (clubId == null || !f.getHomeClub().getId().equals(clubId)) {
            throw new AccessDeniedException("Not a home fixture of your club");
        }
        return f;
    }

    private void requireEditable(Fixture f) {
        if (f.getStatus() != FixtureStatus.SCHEDULED || !f.getMatchDate().isAfter(LocalDateTime.now(clock))) {
            throw new BusinessRuleException(Msg.t("error.ticket.fixtureNotUpcoming"));
        }
    }

    private TicketCategory category(Integer fixtureId, Integer categoryId) {
        return categoryRepository.findById(categoryId).filter(c -> c.getFixture().getId().equals(fixtureId))
                .orElseThrow(() -> new BusinessRuleException(Msg.t("error.ticket.category")));
    }

    private int soldNow(TicketCategory c) {
        Integer sold = categoryRepository.soldNow(c.getId());
        return sold == null ? 0 : sold;
    }

    private static int stadiumCapacity(Fixture f) {
        return f.getStadium() == null || f.getStadium().getCapacity() == null ? 0 : f.getStadium().getCapacity();
    }

    private static void checkStadium(Fixture f, long total) {
        int max = stadiumCapacity(f);
        if (max <= 0) {
            throw new BusinessRuleException(Msg.t("error.ticket.noStadium"));
        }
        if (total > max) {
            throw new BusinessRuleException(Msg.t("error.ticket.overStadium", total, max));
        }
    }

    private static BigDecimal sharePercent(Fixture f) {
        return f.getStadium() == null || f.getStadium().getRevenueSharePercent() == null ? BigDecimal.ZERO
                : f.getStadium().getRevenueSharePercent();
    }

    private static String cut(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }
}
