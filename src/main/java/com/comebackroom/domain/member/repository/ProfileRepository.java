package com.comebackroom.domain.member.repository;

import com.comebackroom.domain.member.entity.Profile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

public interface ProfileRepository extends JpaRepository<Profile, Long> {

    boolean existsByNickname(String nickname);

    List<Profile> findByMemberIdIn(List<Long> memberIds);

    Optional<Profile> findByMemberId(Long memberId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Profile> findWithLockByMemberId(Long memberId);
}
