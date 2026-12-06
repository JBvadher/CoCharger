package com.evshare.user;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UserRoleRepository extends JpaRepository<UserRole, UserRole.Key> {

    @Query("select r.code from UserRole ur join Role r on r.id = ur.id.roleId where ur.id.userId = :userId")
    List<RoleCode> findRoleCodes(@Param("userId") long userId);

    @Query("""
            select count(u) from UserRole ur join Role r on r.id = ur.id.roleId join User u on u.id = ur.id.userId
             where r.code = :code and u.status = :status and u.id <> :excludedUserId""")
    long countUsersWithRoleAndStatusExcluding(@Param("code") RoleCode code, @Param("status") UserStatus status,
                                              @Param("excludedUserId") long excludedUserId);

    /** Pairs of (user id, role code) for a page of users, in one query. */
    @Query("select ur.id.userId, r.code from UserRole ur join Role r on r.id = ur.id.roleId where ur.id.userId in :userIds")
    List<Object[]> findRoleCodesOfUsers(@Param("userIds") Collection<Long> userIds);

    @Query("select count(ur) from UserRole ur join Role r on r.id = ur.id.roleId where r.code = :code")
    long countByRole(@Param("code") RoleCode code);
}
