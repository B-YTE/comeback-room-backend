package com.comebackroom.domain.member.repository;

import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.enums.Provider;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.QueryHints;

import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByLoginId(String loginId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Member> findWithLockByLoginId(String loginId);

    Optional<Member> findByEmailIgnoreCaseAndProvider(String email, Provider provider);

    Optional<Member> findByProviderAndProviderId(Provider provider, String providerId);

    boolean existsByLoginId(String loginId);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByIdAndWithdrawnAtIsNotNull(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    Optional<Member> findWithLockByIdAndWithdrawnAtIsNull(Long id);
}
