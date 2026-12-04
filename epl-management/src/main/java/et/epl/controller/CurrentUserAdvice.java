package et.epl.controller;

import et.epl.security.CurrentUser;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Adds the logged-in user's profile picture ("userPhoto") to every page model (header). */
@ControllerAdvice
public class CurrentUserAdvice {

    private final CurrentUser currentUser;
    private final et.epl.repository.UserRepository userRepository;

    public CurrentUserAdvice(CurrentUser currentUser, et.epl.repository.UserRepository userRepository) {
        this.currentUser = currentUser;
        this.userRepository = userRepository;
    }

    /** The logged-in user's profile picture for the header (null = initials). */
    @ModelAttribute("userPhoto")
    public String userPhoto() {
        return currentUser.find().flatMap(u -> userRepository.findPhotoUrl(u.getId())).orElse(null);
    }

}
