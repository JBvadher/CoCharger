package com.evshare.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.security.CurrentUser;
import java.util.Set;
import org.junit.jupiter.api.Test;

class UserDirectoryServiceTest {

    final UserRepository users = mock(UserRepository.class);
    final UserDirectoryService service = new UserDirectoryService(users, mock(UserProfileRepository.class),
            mock(UserRoleRepository.class), mock(UserAccountService.class));

    @Test
    void searchPatternMatchesWildcardsLiterally() {
        assertThat(UserDirectoryService.likePattern(null)).isNull();
        assertThat(UserDirectoryService.likePattern("  ")).isNull();
        assertThat(UserDirectoryService.likePattern(" Asha ")).isEqualTo("%asha%");
        assertThat(UserDirectoryService.likePattern("50%_off\\")).isEqualTo("%50\\%\\_off\\\\%");
    }

    @Test
    void anotherUsersAccountIsForbiddenWithoutTouchingTheDatabase() {
        CurrentUser driver = new CurrentUser(1, "a@b.in", UserStatus.ACTIVE, true, 1, Set.of(RoleCode.DRIVER));
        assertThatThrownBy(() -> service.get(driver, 2))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.FORBIDDEN));
        assertThatThrownBy(() -> service.roles(driver, 2))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.FORBIDDEN));
        verifyNoInteractions(users);
    }
}
