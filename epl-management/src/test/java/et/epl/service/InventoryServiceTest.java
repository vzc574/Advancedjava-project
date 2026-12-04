package et.epl.service;

import et.epl.dto.StockMovementForm;
import et.epl.entity.Club;
import et.epl.entity.InventoryItem;
import et.epl.entity.Player;
import et.epl.entity.StockMovement;
import et.epl.entity.enums.MovementType;
import et.epl.entity.enums.Role;
import et.epl.repository.ClubRepository;
import et.epl.repository.ExpenseRepository;
import et.epl.repository.InventoryItemRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.StockMovementRepository;
import et.epl.repository.UserRepository;
import et.epl.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InventoryServiceTest {

    private final InventoryItemRepository items = mock(InventoryItemRepository.class);
    private final StockMovementRepository movements = mock(StockMovementRepository.class);
    private final PlayerRepository players = mock(PlayerRepository.class);
    private InventoryService service;
    private final UserPrincipal manager = new UserPrincipal(2, "manager1", "x", "Manager", Role.MANAGER, 1, "Club", null, true, true);

    @BeforeEach
    void setUp() {
        service = new InventoryService(items, movements, players, mock(UserRepository.class), mock(ClubRepository.class),
                mock(ExpenseRepository.class), mock(ExpenseService.class), mock(AuditService.class));
        Club club = new Club();
        club.setId(1);
        InventoryItem ball = new InventoryItem();
        ball.setId(4);
        ball.setClub(club);
        ball.setItemName("Match balls");
        ball.setQuantity(10);
        ball.setMinQuantity(20);
        when(items.findById(4)).thenReturn(Optional.of(ball));
        Player p = new Player();
        p.setId(12);
        p.setClub(club);
        p.setFirstName("Abel");
        p.setLastName("Yalew");
        when(players.findById(12)).thenReturn(Optional.of(p));
    }

    private static StockMovementForm form(MovementType type, int q) {
        StockMovementForm f = new StockMovementForm();
        f.setItemId(4);
        f.setType(type);
        f.setQuantity(q);
        f.setPerson("P12");
        return f;
    }

    @Test
    void cannotIssueMoreThanStock() {
        when(items.takeOut(4, 11)).thenReturn(0);   // the conditional UPDATE found quantity < 11
        assertThatThrownBy(() -> service.move(manager, form(MovementType.ISSUED, 11), "ip"))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("Not enough in stock");
        verify(movements, never()).save(any());
    }

    @Test
    void issueWithinStockRecordsMovement() {
        when(items.takeOut(4, 3)).thenReturn(1);
        service.move(manager, form(MovementType.ISSUED, 3), "ip");
        ArgumentCaptor<StockMovement> m = ArgumentCaptor.forClass(StockMovement.class);
        verify(movements).save(m.capture());
        assertThat(m.getValue().getType()).isEqualTo(MovementType.ISSUED);
        assertThat(m.getValue().getQuantity()).isEqualTo(3);
        assertThat(m.getValue().getIssuedToPlayer().getId()).isEqualTo(12);
    }

    @Test
    void cannotReturnMoreThanHeld() {
        when(movements.heldByPlayer(4, 12)).thenReturn(2L);
        assertThatThrownBy(() -> service.move(manager, form(MovementType.RETURNED, 3), "ip"))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("holds only 2");
        verify(items, never()).putIn(anyInt(), anyInt());
        verify(movements, never()).save(any());
    }

    @Test
    void lostNeedsReason() {
        assertThatThrownBy(() -> service.move(manager, form(MovementType.LOST, 1), "ip"))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("reason");
    }

    @Test
    void stockCheckWithFewerRecordsLost() {
        when(items.setCounted(4, 10, 7)).thenReturn(1);
        service.stockCheck(1, 2, 4, 7, "ip");
        ArgumentCaptor<StockMovement> m = ArgumentCaptor.forClass(StockMovement.class);
        verify(movements).save(m.capture());
        assertThat(m.getValue().getType()).isEqualTo(MovementType.LOST);
        assertThat(m.getValue().getQuantity()).isEqualTo(3);
        assertThat(m.getValue().getReason()).isEqualTo(InventoryService.STOCK_CHECK_REASON);
    }

    @Test
    void stockCheckWithMoreRecordsIn() {
        when(items.setCounted(4, 10, 12)).thenReturn(1);
        service.stockCheck(1, 2, 4, 12, "ip");
        ArgumentCaptor<StockMovement> m = ArgumentCaptor.forClass(StockMovement.class);
        verify(movements).save(m.capture());
        assertThat(m.getValue().getType()).isEqualTo(MovementType.IN);
        assertThat(m.getValue().getQuantity()).isEqualTo(2);
    }

    @Test
    void stockCheckWithoutDifferenceRecordsNothing() {
        service.stockCheck(1, 2, 4, 10, "ip");
        verify(movements, never()).save(any());
        verify(items, never()).setCounted(anyInt(), anyInt(), anyInt());
    }
}
