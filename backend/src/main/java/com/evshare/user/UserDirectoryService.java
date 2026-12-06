package com.evshare.user;

import com.evshare.common.api.PageResponse;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.security.CurrentUser;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read access to accounts: a user sees their own account, an admin sees any account and can
 * search all of them (owner-or-admin rule, docs/architecture.md §6).
 */
@Service
class UserDirectoryService {

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final UserRoleRepository userRoles;
    private final UserAccountService accounts;

    UserDirectoryService(UserRepository users, UserProfileRepository profiles, UserRoleRepository userRoles,
                         UserAccountService accounts) {
        this.users = users;
        this.profiles = profiles;
        this.userRoles = userRoles;
        this.accounts = accounts;
    }

    @Transactional(readOnly = true)
    UserResponse get(CurrentUser caller, long userId) {
        caller.requireSelfOrAdmin(userId);
        User user = users.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        return UserResponse.of(user, accounts.rolesOf(userId), profiles.findById(userId).orElse(null));
    }

    @Transactional(readOnly = true)
    UserRolesResponse roles(CurrentUser caller, long userId) {
        caller.requireSelfOrAdmin(userId);
        if (!users.existsById(userId)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return UserRolesResponse.of(userId, accounts.rolesOf(userId));
    }

    /** Admin search by email or name fragment, status and role; newest accounts first. */
    @Transactional(readOnly = true)
    PageResponse<UserSummaryResponse> search(String query, UserStatus status, RoleCode role, int page, int size) {
        Page<User> found = users.search(likePattern(query), status, role,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
        List<Long> ids = found.map(User::getId).getContent();
        Map<Long, UserProfile> profileById = profiles.findAllById(ids).stream()
                .collect(Collectors.toMap(UserProfile::getUserId, Function.identity()));
        Map<Long, Set<RoleCode>> rolesById = new HashMap<>();
        for (Object[] row : userRoles.findRoleCodesOfUsers(ids)) {
            rolesById.computeIfAbsent((Long) row[0], id -> EnumSet.noneOf(RoleCode.class)).add((RoleCode) row[1]);
        }
        return PageResponse.from(found, user -> UserSummaryResponse.of(user, profileById.get(user.getId()),
                rolesById.getOrDefault(user.getId(), Set.of())));
    }

    /** {@code null} for no filter; LIKE wildcards in the input are matched literally. */
    static String likePattern(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        String escaped = query.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
