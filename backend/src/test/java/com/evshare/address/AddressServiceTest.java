package com.evshare.address;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.security.CurrentUser;
import com.evshare.user.RoleCode;
import com.evshare.user.UserStatus;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AddressServiceTest {

    final AddressRepository repository = mock(AddressRepository.class);
    final AddressService service = new AddressService(repository, mock(EntityManager.class),
            Clock.fixed(Instant.parse("2026-12-06T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void eleventhAddressIsRejected() {
        when(repository.countByUserIdAndTypeInAndDeletedAtIsNull(1, AddressService.MANAGED_TYPES)).thenReturn(10L);
        assertThatThrownBy(() -> service.create(1, AddressRequestTest.valid()))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.ADDRESS_LIMIT_REACHED);
                    assertThat(e.details()).containsEntry("maxAddresses", 10);
                });
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void addressesOfOtherUsersAreNotFound() {
        when(repository.findByIdAndUserIdAndTypeInAndDeletedAtIsNull(eq(7L), anyLong(), any()))
                .thenReturn(Optional.empty());
        for (Runnable call : new Runnable[] {
                () -> service.get(1, 7), () -> service.update(1, 7, AddressRequestTest.valid()),
                () -> service.delete(1, 7)}) {
            assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class,
                    e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
        }
    }

    @Test
    void deleteIsSoft() {
        Address address = new Address(1);
        when(repository.findByIdAndUserIdAndTypeInAndDeletedAtIsNull(3L, 1L, AddressService.MANAGED_TYPES))
                .thenReturn(Optional.of(address));
        service.delete(1, 3);
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(address, "deletedAt"))
                .isEqualTo(Instant.parse("2026-12-06T10:00:00Z"));
        verify(repository, never()).delete(any());
    }

    @Test
    void onlyTheOwnerOrAnAdminCanListAUsersAddresses() {
        CurrentUser driver = new CurrentUser(1, "a@b.in", UserStatus.ACTIVE, true, 1, Set.of(RoleCode.DRIVER));
        CurrentUser admin = new CurrentUser(9, "x@b.in", UserStatus.ACTIVE, true, 1, Set.of(RoleCode.ADMIN));
        assertThatThrownBy(() -> service.list(driver, 2)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.FORBIDDEN));
        assertThat(service.list(admin, 2)).isEmpty();
        assertThat(service.list(driver, 1)).isEmpty();
    }
}
