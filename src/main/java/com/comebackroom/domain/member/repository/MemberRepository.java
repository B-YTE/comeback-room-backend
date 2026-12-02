package com.comebackroom.domain.member.repository;

import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.enums.Provider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByLoginId(String loginId);

    Optional<Member> findByEmailIgnoreCaseAndProvider(String email, Provider provider);

    boolean existsByLoginId(String loginId);

    boolean existsByEmailIgnoreCase(String email);
}
