package et.epl.service;

import et.epl.dto.UserCreateForm;
import et.epl.entity.Club;
import et.epl.entity.User;
import et.epl.entity.enums.Role;
import et.epl.repository.ClubRepository;
import et.epl.repository.PlayerRepository;
import et.epl.repository.UserRepository;
import et.epl.security.PasswordGenerator;
import et.epl.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserManagementServiceTest {

    private UserRepository users;
    private UserManagementService service;
    private final UserPrincipal director = new UserPrincipal(3, "director1", "x", "Club Director", Role.DIRECTOR, 1,
            "Saint George", null, true, true);

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        ClubRepository clubs = mock(ClubRepository.class);
        Club club = new Club();
        club.setId(1);
        when(clubs.findById(1)).thenReturn(Optional.of(club));
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode(any())).thenReturn("$2a$10$hash");
        service = new UserManagementService(users, mock(PlayerRepository.class), clubs, encoder,
                mock(SessionRegistry.class), mock(AuditService.class));
    }

    private static UserCreateForm form(Role role) {
        UserCreateForm f = new UserCreateForm();
        f.setFullName("New Person");
        f.setUsername("newperson");
        f.setRole(role);
        return f;
    }

    @Test
    void directorCannotCreateADirector() {
        BusinessRuleException e = assertThrows(BusinessRuleException.class,
                () -> service.create(director, form(Role.DIRECTOR), "ip"));
        assertTrue(e.getMessage().contains("only create PLAYER and MANAGER"));
        assertThrows(BusinessRuleException.class, () -> service.create(director, form(Role.ADMIN), "ip"));
        assertThrows(BusinessRuleException.class, () -> service.create(director, form(Role.GOVERNMENT), "ip"));
        verify(users, never()).save(any());
    }

    @Test
    void directorCanCreateAManagerWithATemporaryPassword() {
        var temp = service.create(director, form(Role.MANAGER), "ip");
        assertEquals(PasswordGenerator.LENGTH, temp.password().length());
        verify(users).save(any(User.class));
    }

    @Test
    void cannotDeactivateYourself() {
        User me = new User();
        me.setId(3);
        Club club = new Club();
        club.setId(1);
        me.setClub(club);
        me.setRole(Role.DIRECTOR);
        me.setActive(true);
        when(users.findById(3)).thenReturn(Optional.of(me));
        assertThrows(BusinessRuleException.class, () -> service.setActive(director, 3, false, "ip"));
        verify(users, never()).save(any());
    }

    @Test
    void directorCannotManageAnotherDirectorOrAnotherClub() {
        User otherDirector = new User();
        otherDirector.setId(8);
        Club club = new Club();
        club.setId(1);
        otherDirector.setClub(club);
        otherDirector.setRole(Role.DIRECTOR);
        when(users.findById(8)).thenReturn(Optional.of(otherDirector));
        assertThrows(AccessDeniedException.class, () -> service.setActive(director, 8, false, "ip"));

        User otherClubManager = new User();
        otherClubManager.setId(9);
        Club club2 = new Club();
        club2.setId(2);
        otherClubManager.setClub(club2);
        otherClubManager.setRole(Role.MANAGER);
        when(users.findById(9)).thenReturn(Optional.of(otherClubManager));
        assertThrows(AccessDeniedException.class, () -> service.resetPassword(director, 9, "ip"));
    }

    @Test
    void passwordsAreRandomAndMixed() {
        String a = PasswordGenerator.generate();
        String b = PasswordGenerator.generate();
        assertTrue(!a.equals(b));
        assertTrue(a.chars().anyMatch(Character::isUpperCase) && a.chars().anyMatch(Character::isLowerCase)
                && a.chars().anyMatch(Character::isDigit));
    }
}
