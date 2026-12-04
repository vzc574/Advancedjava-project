package et.epl.service;

import et.epl.dto.ExpenseRequestForm;
import et.epl.dto.InventoryItemForm;
import et.epl.dto.StockMovementForm;
import et.epl.entity.Expense;
import et.epl.entity.InventoryItem;
import et.epl.entity.Player;
import et.epl.entity.StockMovement;
import et.epl.entity.User;
import et.epl.entity.enums.AuditAction;
import et.epl.entity.enums.ExpenseCategory;
import et.epl.entity.enums.ExpenseStatus;
import et.epl.entity.enums.InventoryCategory;
import et.epl.entity.enums.MovementType;
import et.epl.entity.enums.PaymentMethod;
import et.epl.entity.enums.PlayerStatus;
import et.epl.entity.enums.Role;
import et.epl.repository.ClubRepository;
import et.epl.repository.ExpenseRepository;
import et.epl.repository.InventoryItemRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.StockMovementRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * The club store. stock_movements is INSERT ONLY; inventory_items.quantity changes in the SAME transaction.
 * Taking items out uses "UPDATE ... SET quantity = quantity - ? WHERE id = ? AND quantity >= ?", so the stock
 * can never go below 0, even when two people issue items at the same moment.
 */
@Service
public class InventoryService {

    public static final String STOCK_CHECK_REASON = "Stock check difference";

    private final InventoryItemRepository itemRepository;
    private final StockMovementRepository movementRepository;
    private final PlayerRepository playerRepository;
    private final UserRepository userRepository;
    private final ClubRepository clubRepository;
    private final ExpenseRepository expenseRepository;
    private final ExpenseService expenseService;
    private final AuditService auditService;

    public InventoryService(InventoryItemRepository itemRepository, StockMovementRepository movementRepository,
                            PlayerRepository playerRepository, UserRepository userRepository, ClubRepository clubRepository,
                            ExpenseRepository expenseRepository, ExpenseService expenseService, AuditService auditService) {
        this.itemRepository = itemRepository;
        this.movementRepository = movementRepository;
        this.playerRepository = playerRepository;
        this.userRepository = userRepository;
        this.clubRepository = clubRepository;
        this.expenseRepository = expenseRepository;
        this.expenseService = expenseService;
        this.auditService = auditService;
    }

    public record ItemRow(Integer id, String name, InventoryCategory category, int quantity, int minQuantity, boolean low) {
    }

    public record Holding(String itemName, String personName, String personKey, Integer itemId, long quantity) {
    }

    public record PersonOption(String key, String name) {
    }

    public record MovementRow(LocalDateTime date, String itemName, MovementType type, int quantity, String person,
                              String recordedBy, String reason, String note, Integer expenseId) {
    }

    /** Who receives or returns items: "P<id>" = player, "U<id>" = staff user. */
    record Person(Player player, User user) {
        String name() {
            return player != null ? player.getFirstName() + " " + player.getLastName() : user.getFullName();
        }
    }

    // ------------------------------------------------------------------ lists

    @Transactional(readOnly = true)
    public List<ItemRow> items(Integer clubId) {
        return itemRepository.findByClubIdOrderByItemNameAsc(clubId).stream().map(i -> new ItemRow(i.getId(), i.getItemName(),
                i.getCategory(), i.getQuantity(), i.getMinQuantity(), i.getQuantity() < i.getMinQuantity())).toList();
    }

    @Transactional(readOnly = true)
    public List<PersonOption> people(Integer clubId) {
        List<PersonOption> list = new ArrayList<>();
        for (Player p : playerRepository.findByClubIdAndStatusInOrderByLastNameAscFirstNameAsc(clubId,
                EnumSet.of(PlayerStatus.ACTIVE, PlayerStatus.INJURED, PlayerStatus.SUSPENDED))) {
            list.add(new PersonOption("P" + p.getId(), p.getFirstName() + " " + p.getLastName() + " (player)"));
        }
        for (User u : userRepository.findByClubIdAndRoleInAndActiveTrueOrderByFullNameAsc(clubId,
                EnumSet.of(Role.MANAGER, Role.DIRECTOR))) {
            list.add(new PersonOption("U" + u.getId(), u.getFullName() + " (staff)"));
        }
        return list;
    }

    /** Paid EQUIPMENT expenses that an IN movement can point to. */
    @Transactional(readOnly = true)
    public List<Expense> paidEquipmentExpenses(Integer clubId) {
        return expenseRepository.findTop20ByClubIdAndCategoryAndStatusOrderByPaidDateDescIdDesc(clubId,
                ExpenseCategory.EQUIPMENT, ExpenseStatus.PAID);
    }

    @Transactional(readOnly = true)
    public List<Holding> whoHasWhat(Integer clubId) {
        return movementRepository.whoHasWhat(clubId).stream().map(r -> new Holding((String) r[0], (String) r[1],
                r[2] + String.valueOf(r[3]), (Integer) r[4], ((Number) r[5]).longValue())).toList();
    }

    @Transactional(readOnly = true)
    public List<MovementRow> history(Integer clubId, Integer itemId, MovementType type, String personKey,
                                     LocalDate from, LocalDate to) {
        Integer userId = null;
        Integer playerId = null;
        if (personKey != null && personKey.length() > 1) {
            try {
                Integer id = Integer.valueOf(personKey.substring(1));
                if (personKey.charAt(0) == 'P') {
                    playerId = id;
                } else if (personKey.charAt(0) == 'U') {
                    userId = id;
                }
            } catch (NumberFormatException ignored) {
                // a broken filter value is ignored
            }
        }
        return movementRepository.history(clubId, itemId, type, userId, playerId,
                from == null ? null : from.atStartOfDay(), to == null ? null : to.plusDays(1).atStartOfDay()).stream()
                .map(m -> new MovementRow(m.getDate(), m.getItem().getItemName(), m.getType(), m.getQuantity(),
                        m.getIssuedToPlayer() != null ? m.getIssuedToPlayer().getFirstName() + " " + m.getIssuedToPlayer().getLastName()
                                : (m.getIssuedTo() != null ? m.getIssuedTo().getFullName() : null),
                        m.getRecordedBy().getFullName(), m.getReason(), m.getNote(),
                        m.getExpense() == null ? null : m.getExpense().getId())).toList();
    }

    // ------------------------------------------------------------------ items

    @Transactional
    public InventoryItem addItem(Integer clubId, Integer userId, InventoryItemForm form, String ip) {
        InventoryItem item = new InventoryItem();
        item.setClub(clubRepository.getReferenceById(clubId));
        item.setItemName(form.getItemName().trim());
        item.setCategory(form.getCategory());
        item.setMinQuantity(form.getMinQuantity());
        item.setQuantity(0);
        itemRepository.saveAndFlush(item);
        auditService.log(userId, AuditAction.CREATE, "inventory_items", item.getId(), null,
                AuditJson.of("item", item.getItemName(), "category", item.getCategory(), "minQuantity", item.getMinQuantity()), ip);
        int start = form.getInitialQuantity() == null ? 0 : form.getInitialQuantity();
        if (start > 0) {
            itemRepository.putIn(item.getId(), start);
            movementRepository.save(movement(item, MovementType.IN, start, null, userId, null, "Starting stock", null));
            auditService.log(userId, AuditAction.CREATE, "stock_movements", null, null,
                    AuditJson.of("itemId", item.getId(), "type", "IN", "quantity", start), ip);
        }
        return item;
    }

    // ------------------------------------------------------------------ movements

    @Transactional
    public void move(UserPrincipal user, StockMovementForm form, String ip) {
        InventoryItem item = item(form.getItemId(), user.getClubId());
        int q = form.getQuantity();
        Person person = null;
        Expense expense = null;
        String reason = blankToNull(form.getReason());
        switch (form.getType()) {
            case IN -> {
                if (form.getExpenseId() != null) {
                    expense = expenseRepository.findById(form.getExpenseId())
                            .orElseThrow(() -> new BusinessRuleException(Msg.t("error.inventory.expenseNotFound")));
                    if (!expense.getClub().getId().equals(user.getClubId()) || expense.getCategory() != ExpenseCategory.EQUIPMENT
                            || expense.getStatus() != ExpenseStatus.PAID) {
                        throw new BusinessRuleException(Msg.t("error.inventory.onlyAPaidEquipmentExpense"));
                    }
                }
                itemRepository.putIn(item.getId(), q);
            }
            case ISSUED -> {
                person = person(form.getPerson(), user.getClubId());
                if (itemRepository.takeOut(item.getId(), q) == 0) {
                    throw new BusinessRuleException(Msg.t("error.inventory.notEnoughInStockOnly", currentQuantity(item.getId()), item.getItemName()));
                }
            }
            case RETURNED -> {
                person = person(form.getPerson(), user.getClubId());
                long held = person.player() != null ? movementRepository.heldByPlayer(item.getId(), person.player().getId())
                        : movementRepository.heldByUser(item.getId(), person.user().getId());
                if (q > held) {
                    throw new BusinessRuleException(Msg.t("error.inventory.holdsOnly", person.name(), held, item.getItemName()));
                }
                itemRepository.putIn(item.getId(), q);
            }
            case LOST -> {
                if (reason == null) {
                    throw new BusinessRuleException(Msg.t("error.inventory.aReasonIsRequiredFor"));
                }
                if (itemRepository.takeOut(item.getId(), q) == 0) {
                    throw new BusinessRuleException(Msg.t("error.inventory.notEnoughInStockOnly2", currentQuantity(item.getId())));
                }
            }
        }
        movementRepository.save(movement(item, form.getType(), q, person, user.getId(), expense, blankToNull(form.getNote()), reason));
        auditService.log(user.getId(), AuditAction.CREATE, "stock_movements", null, null,
                AuditJson.of("itemId", item.getId(), "item", item.getItemName(), "type", form.getType(), "quantity", q,
                        "person", person == null ? null : person.name(), "expenseId", expense == null ? null : expense.getId(),
                        "reason", reason), ip);
    }

    /**
     * Stock check: the counted quantity becomes the stock; the difference is recorded as LOST
     * (fewer than expected) or IN (more), with the reason "Stock check difference". Returns a message.
     */
    @Transactional
    public String stockCheck(Integer clubId, Integer userId, Integer itemId, int counted, String ip) {
        if (counted < 0) {
            throw new BusinessRuleException(Msg.t("error.inventory.theCountedQuantityCannotBe"));
        }
        InventoryItem item = item(itemId, clubId);
        int expected = item.getQuantity();
        int diff = counted - expected;
        if (diff == 0) {
            return "Stock check: " + counted + " " + item.getItemName() + " - no difference.";
        }
        if (itemRepository.setCounted(itemId, expected, counted) == 0) {
            throw new BusinessRuleException(Msg.t("error.inventory.theStockOfThisItem"));
        }
        MovementType type = diff < 0 ? MovementType.LOST : MovementType.IN;
        movementRepository.save(movement(item, type, Math.abs(diff), null, userId, null,
                "counted " + counted + ", system had " + expected, STOCK_CHECK_REASON));
        auditService.log(userId, AuditAction.UPDATE, "inventory_items", itemId, AuditJson.of("quantity", expected),
                AuditJson.of("quantity", counted, "stockCheck", true, "movement", type, "difference", diff), ip);
        return "Stock check: " + item.getItemName() + " set to " + counted + " (" + (diff < 0 ? diff + " recorded as LOST"
                : "+" + diff + " recorded as IN") + ").";
    }

    /** "Request purchase" for an item: a PENDING EQUIPMENT expense through ExpenseService. */
    @Transactional
    public Expense requestPurchase(UserPrincipal manager, Integer itemId, int quantity, BigDecimal amount, String ip) {
        InventoryItem item = item(itemId, manager.getClubId());
        if (quantity < 1) {
            throw new BusinessRuleException(Msg.t("error.inventory.enterHowManyToBuy"));
        }
        if (amount == null || amount.signum() <= 0) {
            throw new BusinessRuleException(Msg.t("error.inventory.enterTheExpectedCost"));
        }
        ExpenseRequestForm form = new ExpenseRequestForm();
        form.setCategory(ExpenseCategory.EQUIPMENT);
        form.setDescription("Purchase: " + quantity + " x " + item.getItemName() + " (in stock " + item.getQuantity()
                + ", minimum " + item.getMinQuantity() + ")");
        form.setAmount(amount);
        form.setPaymentMethod(PaymentMethod.BANK);
        return expenseService.request(manager, form, ip);
    }

    // ------------------------------------------------------------------ helpers

    private InventoryItem item(Integer itemId, Integer clubId) {
        InventoryItem item = itemRepository.findById(itemId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.inventory.itemNotFound")));
        if (!item.getClub().getId().equals(clubId)) {
            throw new AccessDeniedException("Item of another club");
        }
        return item;
    }

    private int currentQuantity(Integer itemId) {
        return itemRepository.findById(itemId).map(InventoryItem::getQuantity).orElse(0);
    }

    private Person person(String key, Integer clubId) {
        if (key == null || key.length() < 2) {
            throw new BusinessRuleException(Msg.t("error.inventory.chooseThePlayerOrStaff"));
        }
        Integer id;
        try {
            id = Integer.valueOf(key.substring(1));
        } catch (NumberFormatException e) {
            throw new BusinessRuleException(Msg.t("error.inventory.chooseThePlayerOrStaff"));
        }
        if (key.charAt(0) == 'P') {
            Player p = playerRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.inventory.playerNotFound")));
            if (p.getClub() == null || !p.getClub().getId().equals(clubId)) {
                throw new AccessDeniedException("Player of another club");
            }
            return new Person(p, null);
        }
        if (key.charAt(0) == 'U') {
            User u = userRepository.findById(id).orElseThrow(() -> new BusinessRuleException(Msg.t("error.inventory.staffMemberNotFound")));
            if (u.getClub() == null || !u.getClub().getId().equals(clubId)) {
                throw new AccessDeniedException("User of another club");
            }
            return new Person(null, u);
        }
        throw new BusinessRuleException(Msg.t("error.inventory.chooseThePlayerOrStaff"));
    }

    private StockMovement movement(InventoryItem item, MovementType type, int q, Person person, Integer userId,
                                   Expense expense, String note, String reason) {
        StockMovement m = new StockMovement();
        m.setItem(item);
        m.setType(type);
        m.setQuantity(q);
        m.setIssuedTo(person == null ? null : person.user());
        m.setIssuedToPlayer(person == null ? null : person.player());
        m.setRecordedBy(userRepository.getReferenceById(userId));
        m.setExpense(expense);
        m.setNote(note);
        m.setReason(reason);
        return m;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
