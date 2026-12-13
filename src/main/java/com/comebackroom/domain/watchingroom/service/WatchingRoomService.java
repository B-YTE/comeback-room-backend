package com.comebackroom.domain.watchingroom.service;

import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.poll.service.PollService;
import com.comebackroom.domain.tag.dto.NormalizedTag;
import com.comebackroom.domain.tag.service.TagNormalizer;
import com.comebackroom.domain.watchingroom.dto.query.RoomWithParticipantCount;
import com.comebackroom.domain.watchingroom.dto.query.WatchingRoomSearchCondition;
import com.comebackroom.domain.watchingroom.dto.request.CreateWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.dto.request.JoinWatchingRoomRequest;
import com.comebackroom.domain.watchingroom.dto.request.WatchingRoomListRequest;
import com.comebackroom.domain.watchingroom.dto.response.*;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomSort;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import com.comebackroom.domain.watchingroom.event.RoomDeletedEvent;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.presence.RoomPresenceStore;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.youtube.VideoInfo;
import com.comebackroom.domain.watchingroom.youtube.YoutubeVideoResolver;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.exception.GlobalErrorCode;
import com.comebackroom.global.websocket.ticket.WebSocketTicketStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.comebackroom.domain.watchingroom.dto.response.PopularWatchingRoomListResponse.PopularWatchingRoomResponse;
import com.comebackroom.domain.watchingroom.dto.response.WatchingRoomParticipantListResponse.WatchingRoomParticipantResponse;
import com.comebackroom.domain.watchingroom.dto.response.MyWatchingRoomListResponse.MyWatchingRoomResponse;
import com.comebackroom.domain.watchingroom.dto.response.WatchingHistoryListResponse.WatchingHistoryResponse;
import com.comebackroom.domain.watchingroom.dto.response.WatchingRoomListResponse.WatchingRoomResponse;

@Slf4j
@Service
@RequiredArgsConstructor
public class WatchingRoomService {

    private static final int POPULAR_ROOM_LIMIT = 10;
    private static final long POPULAR_PERIOD_DAYS = 7;

    private final Clock clock;

    private final RoomPresenceStore presenceStore;
    private final WebSocketTicketStore ticketStore;

    private final WatchingRoomTagService watchingRoomTagService;

    private final WatchingRoomCreator roomCreator;
    private final YoutubeVideoResolver videoResolver;

    private final PollService pollService;
    private final TagNormalizer tagNormalizer;

    private final WatchingRoomRepository watchingRoomRepository;
    private final RoomParticipantRepository roomParticipantRepository;
    private final MemberRepository memberRepository;
    private final ProfileRepository profileRepository;

    private final ApplicationEventPublisher eventPublisher;


    // 시청방 참가
    // Redis 대기 동안 DB 커넥션을 붙잡지 않기 위해 @Transactional 생략
    public JoinWatchingRoomResponse joinRoom(
            Long roomId, Long requesterId, JoinWatchingRoomRequest request
    ) {
        LocalDateTime now = LocalDateTime.now(clock);
        WatchingRoom room = getRoom(roomId);

        if (!room.isJoinableAt(now)) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_JOINABLE);
        }

        if (requiresPrivateCode(room, requesterId)) {
            validatePrivateCode(room, request.privateCode());
        }

        boolean isReserved = presenceStore.reserve(
                roomId, requesterId, room.getMaxParticipants(), WebSocketTicketStore.TTL
        );
        if (!isReserved) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_FULL);
        }

        String tabId = UUID.randomUUID().toString();
        String ticket = ticketStore.issue(requesterId, roomId, tabId);

        boolean live = room.isLiveAt(now);
        if (live) {
            recordParticipation(room, requesterId);
        }

        log.info("시청방 참가 성공 roomId={} memberId={} tabId={} live={}", roomId, requesterId, tabId, live);
        return JoinWatchingRoomResponse.of(
                roomId, live ? RoomStatus.LIVE : RoomStatus.SCHEDULED,
                now, ticket, tabId, WebSocketTicketStore.TTL
        );
    }

    // 시청방 나가기
    public void leaveRoom(Long roomId, Long requesterId, String tabId) {
        if (!watchingRoomRepository.existsById(roomId)) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND);
        }

        try {
            boolean fullyLeft = presenceStore.disconnect(roomId, requesterId, tabId);
            log.info("시청방 나가기 성공 roomId={} memberId={} tabId={} fullyLeft={}",
                    roomId, requesterId, tabId, fullyLeft);
        } catch (RuntimeException e) {
            log.error("시청방 나가기 처리 실패 roomId={} memberId={} tabId={}", roomId, requesterId, tabId, e);
        }
    }

    // 인기 시청방 목록 조회
    @Transactional(readOnly = true)
    public PopularWatchingRoomListResponse getPopularRooms() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime since = now.minusDays(POPULAR_PERIOD_DAYS);

        List<RoomWithParticipantCount> popularRooms = roomParticipantRepository
                .findPopularRooms(now, since, PageRequest.of(0, POPULAR_ROOM_LIMIT));
        if (popularRooms.isEmpty()) {
            return PopularWatchingRoomListResponse.of(List.of());
        }

        List<Long> hostIds = popularRooms.stream()
                .map(popularRoom -> popularRoom.room().getHost().getId())
                .distinct().toList();
        Map<Long, Profile> profileByMemberId = toProfileByMemberId(profileRepository.findByMemberIdIn(hostIds));

        return PopularWatchingRoomListResponse.of(
                toPopularRoomResponses(popularRooms, profileByMemberId)
        );
    }

    // 시청방 생성
    public CreateWatchingRoomResponse createRoom(
            Long requesterId, CreateWatchingRoomRequest request
    ) {
        LocalDateTime now = LocalDateTime.now(clock);

        validateStartAt(request.startAt(), now);

        Profile profile = profileRepository.findByMemberId(requesterId)
                .orElseThrow(() -> new BusinessException(GlobalErrorCode.UNAUTHORIZED));

        VideoInfo video = videoResolver.resolve(request.videoUrl());

        CreatedWatchingRoom createdRoom = createOrThrowConflict(
                requesterId, request, video, now
        );

        log.info("시청방 생성 성공 roomId={} memberId={}", createdRoom.room().getId(), requesterId);
        return CreateWatchingRoomResponse.of(createdRoom, profile.getNickname());
    }

    // 시청방 삭제
    @Transactional
    public void deleteRoom(Long requesterId, Long roomId) {
        // 방 잠금으로 시작 전환과의 동시 실행을 방지
        WatchingRoom room = watchingRoomRepository.findWithLockById(roomId)
                .orElseThrow(() -> new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND));

        // 잠금 획득 후 현재 시각을 조회해 대기 중 발생한 시간 변경을 반영한다
        LocalDateTime now = LocalDateTime.now(clock);

        validateDeletable(requesterId, room, now);

        watchingRoomTagService.detachAll(roomId);

        pollService.deleteAllByRoomId(roomId);

        eventPublisher.publishEvent(RoomDeletedEvent.from(room));

        // chats, reactions는 FK ON DELETE CASCADE로 방과 함께 DB가 삭제한다
        watchingRoomRepository.delete(room);
    }

    private void validateDeletable(Long memberId, WatchingRoom room, LocalDateTime now) {
        if (!room.isHost(memberId)) {
            throw new BusinessException(WatchingRoomErrorCode.NOT_WATCHING_ROOM_HOST);
        }
        if (!room.isDeletableAt(now)) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_DELETABLE);
        }
    }

    // 시청방 참여자 목록 조회
    public WatchingRoomParticipantListResponse getRoomParticipants(Long roomId, Long requesterId) {
        LocalDateTime now = LocalDateTime.now(clock);

        WatchingRoom room = getRoom(roomId);

        if (room.statusAt(now) == RoomStatus.ENDED) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_ALREADY_ENDED);
        }

        if (!presenceStore.isConnected(roomId, requesterId)) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_JOINED);
        }

        List<Long> participantIds = presenceStore.findMemberIds(room.getId());
        List<Profile> profiles = participantIds.isEmpty()
                ? List.of()
                : profileRepository.findByMemberIdIn(participantIds);

        return WatchingRoomParticipantListResponse.of(
                toParticipantResponses(profiles, room.getHost().getId())
        );
    }

    // 시청방 상세 조회
    public WatchingRoomDetailResponse getRoomDetail(Long roomId, Long requesterId) {
        LocalDateTime now = LocalDateTime.now(clock);

        WatchingRoom room = getRoom(roomId);

        Profile hostProfile = profileRepository.findByMemberId(room.getHost().getId())
                .orElseThrow(() -> new IllegalStateException(
                        "방장 프로필이 없습니다. roomId=" + roomId + ", hostId=" + room.getHost().getId()));
        Integer currentParticipants = room.statusAt(now) != RoomStatus.ENDED
                ? Math.toIntExact(presenceStore.countMembers(roomId)) : null;
        Integer totalParticipants = room.statusAt(now) == RoomStatus.ENDED
                ? Math.toIntExact(roomParticipantRepository.countByRoomId(roomId))
                : null;
        List<String> tagNames = watchingRoomTagService.getDisplayNames(roomId);

        return WatchingRoomDetailResponse.of(
                now, room, hostProfile, requesterId,
                currentParticipants, totalParticipants, tagNames
        );
    }

    // 내가 만든 방 목록 조회
    @Transactional(readOnly = true)
    public MyWatchingRoomListResponse getMyRooms(
            Long requesterId, List<String> tags, Integer page, Integer size
    ) {
        LocalDateTime now = LocalDateTime.now(clock);

        Page<WatchingRoom> myRoomsPage = findMyRoomPage(requesterId, tags, PageRequest.of(page, size));
        List<WatchingRoom> myRooms = myRoomsPage.getContent();

        Map<Long, List<String>> tagNamesByRoomId = watchingRoomTagService.getDisplayNamesByRoomIds(
                myRooms.stream().map(WatchingRoom::getId).toList()
        );

        return MyWatchingRoomListResponse.of(
                toMyRoomResponses(myRooms, now, tagNamesByRoomId),
                myRoomsPage.getNumber(), myRoomsPage.getSize(),
                myRoomsPage.getTotalPages(), myRoomsPage.hasNext()
        );
    }

    // 시청 기록 목록 조회
    @Transactional(readOnly = true)
    public WatchingHistoryListResponse getMyHistories(
            Long requesterId, List<String> tags, Integer page, Integer size
    ) {
        LocalDateTime now = LocalDateTime.now(clock);

        Page<WatchingRoom> myHistoryPage = findMyHistoryPage(requesterId, tags, PageRequest.of(page, size));
        List<WatchingRoom> myHistories = myHistoryPage.getContent();

        Map<Long, List<String>> tagNamesByRoomId = watchingRoomTagService.getDisplayNamesByRoomIds(
                myHistories.stream().map(WatchingRoom::getId).toList()
        );

        return WatchingHistoryListResponse.of(
                toMyHistoryResponses(myHistories, now, tagNamesByRoomId),
                myHistoryPage.getNumber(), myHistoryPage.getSize(),
                myHistoryPage.getTotalPages(), myHistoryPage.hasNext()
        );
    }

    // 시청방 목록 조회
    public WatchingRoomListResponse getRooms(WatchingRoomListRequest request) {
        LocalDateTime now = LocalDateTime.now(clock);

        // Redis에는 방 목록이 없어 DB에서 입장 가능한 방 id(startAt - 30분 <= now < endedAt)를 먼저 조회한 뒤,
        // 해당 방들의 접속 인원을 Redis pipeline으로 일괄 조회
        List<Long> joinableRoomIds = watchingRoomRepository.findJoinableRoomIds(now);
        Map<Long, Long> countByRoomId = presenceStore.countMembersByRoomIds(joinableRoomIds);
        long watchingNow = countByRoomId.values().stream().mapToLong(Long::longValue).sum();

        // 정렬에 따라 조회
        WatchingRoomSearchCondition condition = toSearchCondition(request, now);
        Pageable pageable = PageRequest.of(request.page(), request.size());
        Page<WatchingRoom> roomPage = request.sort() == RoomSort.PARTICIPANT
                ? findRoomsOrderByParticipants(condition, pageable, countByRoomId)
                : watchingRoomRepository.searchRooms(condition, request.sort(), pageable);

        List<WatchingRoom> rooms = roomPage.getContent();
        if (rooms.isEmpty()) {
            return WatchingRoomListResponse.of(
                    now, roomPage.getTotalElements(), watchingNow, List.of(),
                    request.page(), request.size(), roomPage.hasNext());
        }

        // 방별 태그 조회
        List<Long> roomIds = rooms.stream().map(WatchingRoom::getId).toList();
        Map<Long, List<String>> tagsByRoomId = watchingRoomTagService.getDisplayNamesByRoomIds(roomIds);

        // 방별 방장 프로필 조회
        List<Long> hostIds = rooms.stream().map(room -> room.getHost().getId()).distinct().toList();
        Map<Long, Profile> profileByMemberId = toProfileByMemberId(profileRepository.findByMemberIdIn(hostIds));

        List<WatchingRoomResponse> responses = rooms.stream()
                .map(room -> WatchingRoomResponse.of(
                        room, profileByMemberId.get(room.getHost().getId()),
                        countByRoomId.getOrDefault(room.getId(), 0L),
                        tagsByRoomId.getOrDefault(room.getId(), List.of()), now
                        )).toList();

        return WatchingRoomListResponse.of(
                now, roomPage.getTotalElements(), watchingNow, responses,
                request.page(), request.size(), roomPage.hasNext()
        );
    }


    // === Helper method ===
    private WatchingRoom getRoom(Long roomId) {
        return watchingRoomRepository.findById(roomId)
                .orElseThrow(() -> new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND));
    }

    private boolean requiresPrivateCode(WatchingRoom room, Long memberId) {
        return !room.getIsPublic()
                && !room.isHost(memberId)
                && !presenceStore.isConnected(room.getId(), memberId)
                && !roomParticipantRepository.existsByRoomIdAndMemberId(room.getId(), memberId);
    }

    private void validatePrivateCode(WatchingRoom room, String privateCode) {
        if (privateCode == null) {
            throw new BusinessException(WatchingRoomErrorCode.PRIVATE_CODE_REQUIRED);
        }
        if (!room.getPrivateCode().equals(privateCode)) {
            throw new BusinessException(WatchingRoomErrorCode.INVALID_PRIVATE_CODE);
        }
    }

    private void recordParticipation(WatchingRoom room, Long memberId) {
        if (roomParticipantRepository.existsByRoomIdAndMemberId(room.getId(), memberId)) {
            return;
        }
        try {
            roomParticipantRepository.save(RoomParticipant.builder()
                    .room(room)
                    .member(memberRepository.getReferenceById(memberId))
                    .build());
        } catch (DataIntegrityViolationException e) {
            if (!roomParticipantRepository.existsByRoomIdAndMemberId(room.getId(), memberId)) {
                throw e;
            }
            log.debug("시청 기록이 동시에 저장되어 넘김 roomId={} memberId={}", room.getId(), memberId);
        }
    }


    // SORT - PARTICIPANT : 인원은 Redis에만 있어서 DB가 정렬 불가,
    // DB는 후보 id를 최신순(createdAt desc, id desc)으로 주고, 자바가 인원 내림차순으로 다시 정렬
    private Page<WatchingRoom> findRoomsOrderByParticipants(
            WatchingRoomSearchCondition condition, Pageable pageable, Map<Long, Long> countByRoomId
    ) {
        List<Long> roomIds = new ArrayList<>(watchingRoomRepository.findFilteredRoomIds(condition));
        Comparator<Long> byParticipantsDesc = Comparator
                .comparingLong((Long roomId) -> countByRoomId.getOrDefault(roomId, 0L))
                .reversed();
        roomIds.sort(byParticipantsDesc);

        long total = roomIds.size();
        long from = pageable.getOffset();
        if (from >= total) {
            return new PageImpl<>(List.of(), pageable, total);
        }
        int to = (int) Math.min(from + pageable.getPageSize(), total);
        List<Long> pageRoomIds = roomIds.subList((int) from, to);

        Map<Long, WatchingRoom> roomById = watchingRoomRepository.findAllById(pageRoomIds).stream()
                .collect(Collectors.toMap(WatchingRoom::getId, Function.identity()));
        List<WatchingRoom> rooms = pageRoomIds.stream()
                .map(roomById::get).filter(Objects::nonNull).toList();
        return new PageImpl<>(rooms, pageable, total);
    }


    private Map<Long, Profile> toProfileByMemberId(List<Profile> profiles) {
        Map<Long, Profile> profileByMemberId = new HashMap<>();
        for (Profile profile : profiles) {
            profileByMemberId.put(profile.getMember().getId(), profile);
        }
        return profileByMemberId;
    }

    private Page<WatchingRoom> findMyRoomPage(Long memberId, List<String> tags, Pageable pageable) {
        List<String> names = tagNormalizer.normalizeDistinct(tags).stream()
                .map(NormalizedTag::name).toList();
        if (names.isEmpty()) {
            return watchingRoomRepository.findMyRooms(memberId, pageable);
        }
        return watchingRoomRepository.findMyRoomsWithAllTags(memberId, names, names.size(), pageable);
    }

    private Page<WatchingRoom> findMyHistoryPage(Long memberId, List<String> tags, Pageable pageable) {
        List<String> names = tagNormalizer.normalizeDistinct(tags).stream()
                .map(NormalizedTag::name).toList();
        if (names.isEmpty()) {
            return roomParticipantRepository.findMyHistories(memberId, pageable);
        }
        return roomParticipantRepository.findMyHistoriesWithAllTags(memberId, names, names.size(), pageable);
    }

    private List<PopularWatchingRoomResponse> toPopularRoomResponses(
            List<RoomWithParticipantCount> popularRooms, Map<Long, Profile> profileByMemberId
    ) {
        List<PopularWatchingRoomResponse> responses = new ArrayList<>();
        for (RoomWithParticipantCount popularRoom : popularRooms) {
            WatchingRoom room = popularRoom.room();
            Long hostId = room.getHost().getId();
            Profile hostProfile = profileByMemberId.get(hostId);
            responses.add(PopularWatchingRoomResponse.of(
                    room, hostProfile, Math.toIntExact(popularRoom.totalParticipants())
            ));
        }
        return responses;
    }

    private List<WatchingRoomParticipantResponse> toParticipantResponses(List<Profile> profiles, Long hostId) {
        List<WatchingRoomParticipantResponse> responses = new ArrayList<>();
        for (Profile profile : profiles) {
            WatchingRoomParticipantResponse response = WatchingRoomParticipantResponse.of(profile, hostId);
            if (response.isHost()) { responses.addFirst(response); } // 방장은 맨 앞
            else { responses.add(response); }
        }
        return responses;
    }

    private List<MyWatchingRoomResponse> toMyRoomResponses(
            List<WatchingRoom> rooms, LocalDateTime now, Map<Long, List<String>> tagNamesByRoomId
    ) {
        List<MyWatchingRoomResponse> responses = new ArrayList<>();
        for (WatchingRoom room : rooms) {
            responses.add(MyWatchingRoomResponse.of(
                    room, tagNamesByRoomId.getOrDefault(room.getId(), List.of()), now)
            );
        }
        return responses;
    }

    private List<WatchingHistoryResponse> toMyHistoryResponses(
            List<WatchingRoom> rooms, LocalDateTime now, Map<Long, List<String>> tagNamesByRoomId
    ) {
        List<WatchingHistoryResponse> responses = new ArrayList<>();
        for (WatchingRoom room : rooms) {
            responses.add(WatchingHistoryResponse.of(
                    room, tagNamesByRoomId.getOrDefault(room.getId(), List.of()), now)
            );
        }
        return responses;
    }

    private WatchingRoomSearchCondition toSearchCondition(WatchingRoomListRequest request, LocalDateTime now) {
        String keyword = request.keyword();
        String normalizedKeyword = keyword == null
                ? null
                : tagNormalizer.normalizeDistinct(List.of(keyword)).get(0).name(); // 태그 검색용 정규화
        return new WatchingRoomSearchCondition(now, request.status(), request.visibility(), keyword, normalizedKeyword);
    }

    private void validateStartAt(LocalDateTime startAt, LocalDateTime now) {
        if (startAt.isBefore(now.plusMinutes(5)) || startAt.isAfter(now.plusDays(30))) {
            throw new BusinessException(WatchingRoomErrorCode.INVALID_START_TIME);
        }
    }

    private CreatedWatchingRoom createOrThrowConflict(
            Long hostId, CreateWatchingRoomRequest request, VideoInfo video, LocalDateTime now
    ) {
        try {
            return roomCreator.createWithTags(hostId, request, video, now);
        } catch (PessimisticLockingFailureException e) {
            log.warn("시청방 생성 락 대기 실패 memberId={}", hostId);
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_CREATE_CONFLICT);
        }
    }

}
