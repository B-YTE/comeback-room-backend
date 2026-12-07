package com.comebackroom.domain.member.repository;

import com.comebackroom.domain.member.entity.Profile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

import java.util.Optional;

public interface ProfileRepository extends JpaRepository<Profile, Long> {

    boolean existsByNickname(String nickname);

    List<Profile> findByMemberIdIn(List<Long> memberIds);

    Optional<Profile> findByMemberId(Long memberId);
}
