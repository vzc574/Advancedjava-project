package et.epl.security;

import et.epl.entity.enums.Role;

/** Where each role's dashboard is. Used after login and by GET /dashboard. */
public final class RoleUrls {

    private RoleUrls() {
    }

    public static String dashboardFor(Role role) {
        return switch (role) {
            case PLAYER -> "/player/dashboard";
            case MANAGER -> "/manager/dashboard";
            case DIRECTOR -> "/director/dashboard";
            case ADMIN -> "/admin/dashboard";
            case GOVERNMENT -> "/government/dashboard";
            case GATE -> "/gate/scan";
            case REFEREE -> "/referee/dashboard";
            case MEDICAL -> "/medical/dashboard";
            case ACADEMY -> "/academy/dashboard";
        };
    }
}
