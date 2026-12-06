package com.evshare.host;

/** Admin view of a host application: the account owner's contact details and the onboarding data. */
public record AdminHostDetailResponse(Account account, HostOnboardingResponse onboarding) {

    public record Account(long userId, String email, String fullName, String phone, boolean phoneVerified) {
    }
}
