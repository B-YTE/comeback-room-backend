package com.comebackroom.domain.member.repository;

import com.comebackroom.domain.member.entity.Profile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface ProfileRepository extends JpaRepository<Profile, Long> {

    boolean existsByNickname(String nickname);

    List<Profile> findByMemberIdIn(List<Long> memberIds);

    Optional<Profile> findByMemberId(Long memberId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Profile> findWithLockByMemberId(Long memberId);

    List<Profile> findAllByPendingImageDeletionKeyIsNotNull();

    @Transactional
    @Modifying
    @Query("""
            update Profile profile set profile.pendingImageDeletionKey = null
            where profile.id = :profileId and profile.pendingImageDeletionKey = :key
            """)
    void clearPendingImageDeletionKey(@Param("profileId") Long profileId, @Param("key") String key);
}
