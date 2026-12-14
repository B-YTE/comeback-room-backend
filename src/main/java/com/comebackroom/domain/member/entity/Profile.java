package com.comebackroom.domain.member.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;

@Entity
@Table(name = "profiles")
@Getter
@DynamicUpdate
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Profile {

    public static final String NICKNAME_UNIQUE_CONSTRAINT = "uk_profiles_nickname";
    private static final String WITHDRAWN_NICKNAME = "탈퇴한 회원";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id", nullable = false, unique = true)
    private Member member;

    @Column(name = "nickname", length = 50, nullable = false)
    private String nickname;

    @Column(name = "profile_image_url", length = 500)
    private String profileImageUrl;

    @Column(name = "pending_image_deletion_key", length = 500)
    private String pendingImageDeletionKey;

    @Builder
    private Profile(Member member, String nickname, String profileImageUrl) {
        this.member = member;
        this.nickname = nickname;
        this.profileImageUrl = profileImageUrl;
    }

    public void updateNickname(String nickname) {
        this.nickname = nickname;
    }

    public void updateProfileImage(String profileImageUrl) {
        this.profileImageUrl = profileImageUrl;
    }

    public boolean isAnonymized() {
        return WITHDRAWN_NICKNAME.equals(nickname);
    }

    public void anonymize(String imageDeletionKey) {
        nickname = WITHDRAWN_NICKNAME;
        profileImageUrl = null;
        pendingImageDeletionKey = imageDeletionKey;
    }
}
