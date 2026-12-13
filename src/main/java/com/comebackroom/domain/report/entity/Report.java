package com.comebackroom.domain.report.entity;

import com.comebackroom.domain.reaction.enums.ReactionType;
import com.comebackroom.domain.report.enums.ReportStatus;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.global.entity.BaseCreatedEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.List;

@Entity
@Table(name = "reports")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Report extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "room_id", unique = true, nullable = false)
    private WatchingRoom room;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false)
    private ReportStatus status;

    @Column(name = "total_participants")
    private Integer totalParticipants;

    @Column(name = "chat_count")
    private Integer chatCount;

    @Column(name = "total_reaction_count")
    private Integer totalReactionCount;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "reaction_statistics")
    private List<ReactionStatistic> reactionStatistics;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "popular_scenes")
    private List<PopularScene> popularScenes;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "reaction_timeline")
    private List<TimelineBucket> reactionTimeline;

    private Report(WatchingRoom room) {
        this.room = room;
        this.status = ReportStatus.GENERATING;
    }

    public static Report generating(WatchingRoom room) {
        return new Report(room);
    }

    public void complete(int totalParticipants, int chatCount, int totalReactionCount,
                         List<ReactionStatistic> reactionStatistics,
                         List<PopularScene> popularScenes,
                         List<TimelineBucket> reactionTimeline) {
        if (status == ReportStatus.COMPLETED) {
            throw new IllegalStateException("이미 완료된 리포트입니다. reportId=" + id);
        }
        this.totalParticipants = totalParticipants;
        this.chatCount = chatCount;
        this.totalReactionCount = totalReactionCount;
        this.reactionStatistics = List.copyOf(reactionStatistics);
        this.popularScenes = List.copyOf(popularScenes);
        this.reactionTimeline = List.copyOf(reactionTimeline);
        this.status = ReportStatus.COMPLETED;
    }

    public void fail() {
        if (status == ReportStatus.COMPLETED) {
            throw new IllegalStateException("완료된 리포트는 실패로 바꿀 수 없습니다. reportId=" + id);
        }
        this.status = ReportStatus.FAILED;
    }

    public boolean isCompleted() {
        return status == ReportStatus.COMPLETED;
    }
}
