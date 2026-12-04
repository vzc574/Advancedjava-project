package et.epl.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** admin/agents: register a players' agent. */
@Getter
@Setter
@NoArgsConstructor
public class AgentForm {

    @NotBlank(message = "{validation.agentForm.enterTheAgentSFull}")
    @Size(max = 120, message = "{validation.agentForm.theNameCanHaveAt}")
    private String fullName;

    @NotBlank(message = "{validation.agentForm.enterTheLicenceNumber}")
    @Size(max = 40, message = "{validation.agentForm.theLicenceNumberCanHave}")
    @Pattern(regexp = "[A-Za-z0-9/ -]+", message = "{validation.agentForm.theLicenceNumberMayContain}")
    private String licenceNo;

    @Size(max = 30, message = "{validation.agentForm.thePhoneNumberCanHave}")
    @Pattern(regexp = "^$|^\\+?[0-9 ]{7,20}$", message = "{validation.agentForm.enterAValidPhoneNumber}")
    private String phone;

    @Email(message = "{validation.agentForm.enterAValidEmailAddress}")
    @Size(max = 120, message = "{validation.agentForm.theEmailCanHaveAt}")
    private String email;
}
