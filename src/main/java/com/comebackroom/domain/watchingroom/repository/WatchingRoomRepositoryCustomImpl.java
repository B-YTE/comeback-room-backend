package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.domain.watchingroom.dto.query.WatchingRoomSearchCondition;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomSort;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.CaseBuilder;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static com.comebackroom.domain.member.entity.QProfile.profile;
import static com.comebackroom.domain.watchingroom.entity.QWatchingRoom.watchingRoom;
import static com.comebackroom.domain.watchingroom.entity.QWatchingRoomTag.watchingRoomTag;


@Transactional(readOnly = true)
public class WatchingRoomRepositoryCustomImpl implements WatchingRoomRepositoryCustom{

    private final JPAQueryFactory queryFactory;

    public WatchingRoomRepositoryCustomImpl(EntityManager entityManager) {
        this.queryFactory = new JPAQueryFactory(entityManager);
    }


    @Override
    public List<Long> findJoinableRoomIds(LocalDateTime now) {
        return queryFactory
                .select(watchingRoom.id)
                .from(watchingRoom)
                .where(
                        watchingRoom.endedAt.gt(now),
                        watchingRoom.startAt.loe(now.plus(WatchingRoom.ENTRY_OPEN_BEFORE_START))
                )
                .fetch();
    }

    @Override
    public Page<WatchingRoom> searchRooms(WatchingRoomSearchCondition condition, RoomSort sort, Pageable pageable) {
        List<WatchingRoom> rooms = queryFactory
                .selectFrom(watchingRoom)
                .where(filters(condition))
                .orderBy(orderSpecifiers(sort, condition))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        Long total = queryFactory
                .select(watchingRoom.count())
                .from(watchingRoom)
                .where(filters(condition))
                .fetchOne();

        return new PageImpl<>(rooms, pageable, total == null ? 0L : total);
    }

    @Override
    public List<Long> findFilteredRoomIds(WatchingRoomSearchCondition condition) {
        return queryFactory
                .select(watchingRoom.id)
                .from(watchingRoom)
                .where(filters(condition))
                .orderBy(watchingRoom.createdAt.desc(), watchingRoom.id.desc())
                .fetch();
    }


    // === filter ===

    private BooleanExpression[] filters(WatchingRoomSearchCondition condition) {
        return new BooleanExpression[] {
                notEnded(condition.now()),
                statusMatches(condition),
                visibilityMatches(condition),
                keywordMatches(condition)
        };
    }

    // 종료되지 않은 방(LIVE + SCHEDULED)
    private BooleanExpression notEnded(LocalDateTime now) {
        return watchingRoom.endedAt.gt(now);
    }

    // SCHEDULED는 now < startAt, LIVE는 startAt <= now < endedAt
    private BooleanExpression statusMatches(WatchingRoomSearchCondition condition) {
        return switch (condition.status()) {
            case ALL -> null;
            case LIVE -> watchingRoom.startAt.loe(condition.now());
            case SCHEDULED -> watchingRoom.startAt.gt(condition.now());
        };
    }

    private BooleanExpression visibilityMatches(WatchingRoomSearchCondition condition) {
        return switch (condition.visibility()) {
            case ALL -> null;
            case PUBLIC -> watchingRoom.isPublic.isTrue();
            case PRIVATE -> watchingRoom.isPublic.isFalse();
        };
    }

    private BooleanExpression keywordMatches(WatchingRoomSearchCondition condition) {
        String keyword = condition.keyword();
        if (keyword == null) {
            return null;
        }
        return watchingRoom.title.containsIgnoreCase(keyword)
                .or(watchingRoom.videoTitle.containsIgnoreCase(keyword))
                .or(hostNicknameContains(keyword))
                .or(tagNameContains(condition.normalizedKeyword()));
    }

    private BooleanExpression hostNicknameContains(String keyword) {
        return JPAExpressions.selectOne()
                .from(profile)
                .where(
                        profile.member.id.eq(watchingRoom.host.id),
                        profile.nickname.containsIgnoreCase(keyword)
                )
                .exists();
    }

    private BooleanExpression tagNameContains(String normalizedKeyword) {
        return JPAExpressions.selectOne()
                .from(watchingRoomTag)
                .where(
                        watchingRoomTag.room.id.eq(watchingRoom.id),
                        watchingRoomTag.tag.name.contains(normalizedKeyword)
                )
                .exists();
    }


    // === order ===

    private OrderSpecifier<?>[] orderSpecifiers(RoomSort sort, WatchingRoomSearchCondition condition) {
        return switch (sort) {
            case LATEST -> new OrderSpecifier<?>[]{watchingRoom.createdAt.desc(), watchingRoom.id.desc()};
            // 생성 시각이 늦은 방부터, 같으면 roomId 내림차순
            case START -> switch (condition.status()) {
                // LIVE: 시작한 지 얼마 안 된 방 = startAt 늦은 순
                case LIVE -> new OrderSpecifier<?>[]{watchingRoom.startAt.desc(), watchingRoom.id.desc()};
                // SCHEDULED: 시작이 임박한 방 = startAt 이른 순
                case SCHEDULED -> new OrderSpecifier<?>[]{watchingRoom.startAt.asc(), watchingRoom.id.desc()};
                case ALL -> startOrderOfAll(condition.now());
            };
            case PARTICIPANT -> throw new IllegalArgumentException("PARTICIPANT 정렬은 DB에서 처리할 수 없습니다.");
        };
    }

    // START + ALL: LIVE 먼저 -> SCHEDULED
    // LIVE는 startAt 늦은 순, SCHEDULED는 startAt 이른 순.
    private OrderSpecifier<?>[] startOrderOfAll(LocalDateTime now) {
        BooleanExpression live = watchingRoom.startAt.loe(now);
        return new OrderSpecifier<?>[]{
                // 1) 그룹: LIVE(0) 먼저, SCHEDULED(1) 나중
                new CaseBuilder().when(live).then(0).otherwise(1).asc(),
                // 2) LIVE끼리 startAt 늦은 순. SCHEDULED는 now로 통일해서 서로 동점이 되게 한다
                new CaseBuilder().when(live).then(watchingRoom.startAt).otherwise(now).desc(),
                // 3) SCHEDULED끼리 startAt 이른 순
                watchingRoom.startAt.asc(),
                watchingRoom.id.desc()
        };
    }

}
