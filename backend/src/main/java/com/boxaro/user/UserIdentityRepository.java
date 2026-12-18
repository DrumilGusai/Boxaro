package com.boxaro.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface UserIdentityRepository extends JpaRepository<UserIdentity, UUID> {

    @Query("select ui from UserIdentity ui join fetch ui.user where ui.provider = :provider and ui.providerSubject = :providerSubject")
    Optional<UserIdentity> findWithUserByProviderAndProviderSubject(OAuthProvider provider, String providerSubject);
}
