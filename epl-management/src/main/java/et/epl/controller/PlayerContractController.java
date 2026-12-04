package et.epl.controller;

import et.epl.security.CurrentUser;
import et.epl.service.PlayerContractService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** player/contract: the logged-in player's own contract (the player id comes from the login, never from the URL). */
@Controller
public class PlayerContractController {

    private final PlayerContractService contracts;
    private final CurrentUser currentUser;

    public PlayerContractController(PlayerContractService contracts, CurrentUser currentUser) {
        this.contracts = contracts;
        this.currentUser = currentUser;
    }

    @GetMapping("/player/contract")
    public String contract(Model model) {
        model.addAttribute("v", contracts.forPlayer(currentUser.playerId()));
        return "player/player-contract";
    }
}
