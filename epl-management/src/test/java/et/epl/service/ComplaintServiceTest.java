package et.epl.service;

import et.epl.dto.ComplaintForm;
import et.epl.entity.Complaint;
import et.epl.entity.Player;
import et.epl.entity.enums.ComplaintStatus;
import et.epl.repository.ComplaintRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ComplaintServiceTest {

    private ComplaintRepository complaints;
    private ComplaintService service;
    private Complaint complaint;

    @BeforeEach
    void setUp() {
        complaints = mock(ComplaintRepository.class);
        service = new ComplaintService(complaints, mock(PlayerRepository.class), mock(UserRepository.class),
                mock(AuditService.class), Clock.systemUTC());
        Player player = new Player();
        player.setFirstName("Abel");
        complaint = new Complaint();
        complaint.setId(1);
        complaint.setPlayer(player);
        complaint.setStatus(ComplaintStatus.OPEN);
        when(complaints.findById(1)).thenReturn(Optional.of(complaint));
    }

    @Test
    void secondOpenComplaintIsRefused() {
        when(complaints.existsByPlayerIdAndStatusIn(eq(1), any())).thenReturn(true);
        ComplaintForm form = new ComplaintForm();
        form.setSubject("Again");
        form.setDescription("Still not paid");
        form.setAmountOwed(BigDecimal.TEN);
        assertThrows(BusinessRuleException.class, () -> service.file(1, 6, form, "ip"));
        verify(complaints, never()).save(any());
    }

    @Test
    void resolveOnlyAfterReview() {
        assertThrows(BusinessRuleException.class, () -> service.resolve(1, 1, "Paid on 5 Dec", "ip"));
        verify(complaints, never()).resolve(anyInt(), any(), any(), any(), any(), any());
    }

    @Test
    void reviewOnlyFromOpen() {
        complaint.setStatus(ComplaintStatus.RESOLVED);
        assertThrows(BusinessRuleException.class, () -> service.startReview(1, 1, "ip"));
    }
}
