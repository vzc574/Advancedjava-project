package et.epl.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The player's answer to a transfer offer (player/transfer-offers), or the admin recording it for a player
 * without an account (then a note is required, checked in TransferService).
 */
@Getter
@Setter
@NoArgsConstructor
public class PlayerDecisionForm {

    @NotNull(message = "{validation.playerDecisionForm.chooseAcceptOrReject}")
    private Boolean accept;

    @Size(max = 255, message = "{validation.playerDecisionForm.theReasonCanHaveAt}")
    private String reason;

    @Size(max = 255, message = "{validation.playerDecisionForm.theNoteCanHaveAt}")
    private String note;
}
