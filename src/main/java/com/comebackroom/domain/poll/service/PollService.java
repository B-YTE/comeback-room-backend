package com.comebackroom.domain.poll.service;

import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.poll.dto.query.PollOptionVoteCount;
import com.comebackroom.domain.poll.dto.request.CreatePollRequest;
import com.comebackroom.domain.poll.dto.request.VotePollRequest;
import com.comebackroom.domain.poll.dto.response.PollListResponse;
import com.comebackroom.domain.poll.dto.response.PollResponse;
import com.comebackroom.domain.poll.entity.Poll;
import com.comebackroom.domain.poll.entity.PollOption;
import com.comebackroom.domain.poll.entity.PollVote;
import com.comebackroom.domain.poll.enums.PollStatus;
import com.comebackroom.domain.poll.exception.PollErrorCode;
import com.comebackroom.domain.poll.repository.PollOptionRepository;
import com.comebackroom.domain.poll.repository.PollRepository;
import com.comebackroom.domain.poll.repository.PollVoteRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.presence.RoomPresenceStore;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.exception.BusinessException;
import org.hibernate.exception.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PollService {

    private static final String UK_POLL_VOTE = "uk_poll_votes_poll_id_member_id";

    private final PollRepository pollRepository;
    private final PollVoteRepository pollVoteRepository;
    private final PollOptionRepository pollOptionRepository;
    private final WatchingRoomRepository watchingRoomRepository;
    private final RoomParticipantRepository roomParticipantRepository;
    private final RoomPresenceStore presenceStore;
    private final MemberRepository memberRepository;
    private final Clock clock;

    @Transactional
    public PollResponse createPoll(Long roomId, Long memberId, CreatePollRequest request) {
        WatchingRoom room = getWatchingRoom(roomId);
        validateHost(room, memberId, PollErrorCode.POLL_CREATE_FORBIDDEN);
        validateRoomNotEnded(room);

        LocalDateTime now = LocalDateTime.now(clock);
        Poll poll = Poll.create(
                room,
                request.question(),
                request.optionContents(),
                now,
                request.durationMinutes()
        );
        pollRepository.save(poll);

        log.info("투표 생성 완료 pollId={}, roomId={}, memberId={}", poll.getId(), roomId, memberId);
        return PollResponse.ofCreated(poll, now);
    }

    @Transactional(readOnly = true)
    public PollListResponse getPolls(Long roomId, Long memberId) {
        WatchingRoom room = getWatchingRoom(roomId);
        validateReadable(room, memberId);

        List<Poll> polls = pollRepository.findAllWithOptionsByRoomId(roomId);
        if (polls.isEmpty()) {
            return PollListResponse.empty();
        }

        List<Long> pollIds = polls.stream()
                .map(Poll::getId)
                .toList();
        Map<Long, PollOptionVoteCount> voteCounts = pollVoteRepository
                .countByPollIds(pollIds, memberId).stream()
                .collect(Collectors.toMap(PollOptionVoteCount::pollOptionId, Function.identity()));

        return PollListResponse.of(polls, voteCounts, LocalDateTime.now(clock));
    }

    @Transactional
    public PollResponse votePoll(Long pollId, Long memberId, VotePollRequest request) {
        Poll poll = getPollForShare(pollId);
        WatchingRoom room = poll.getRoom();
        validateVotable(room, memberId);
        validateRoomNotEnded(room);
        validatePollNotEnded(poll);

        PollOption pollOption = getPollOption(poll, request.pollOptionId());
        validateNotVoted(poll.getId(), memberId);

        Member member = memberRepository.getReferenceById(memberId);
        PollVote vote = PollVote.builder()
                .poll(poll)
                .member(member)
                .pollOption(pollOption)
                .build();
        saveVote(vote);

        Map<Long, PollOptionVoteCount> voteCounts = pollVoteRepository
                .countByPollIds(List.of(poll.getId()), memberId).stream()
                .collect(Collectors.toMap(PollOptionVoteCount::pollOptionId, Function.identity()));

        log.info("투표 참여 완료 pollId={}, pollOptionId={}, memberId={}",
                poll.getId(), pollOption.getId(), memberId);
        return PollResponse.of(poll, voteCounts, LocalDateTime.now(clock));
    }

    @Transactional
    public void deletePoll(Long pollId, Long memberId) {
        Poll poll = getPollForUpdate(pollId);
        validateHost(poll.getRoom(), memberId, PollErrorCode.POLL_DELETE_FORBIDDEN);
        validateRoomNotEnded(poll.getRoom());
        validatePollNotEnded(poll);

        pollVoteRepository.bulkDeleteByPollId(poll.getId());
        pollOptionRepository.bulkDeleteByPollId(poll.getId());
        pollRepository.delete(poll);
        log.info("투표 삭제 완료 pollId={}, roomId={}, memberId={}", poll.getId(), poll.getRoom().getId(), memberId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteAllByRoomId(Long roomId) {
        pollRepository.lockAllByRoomId(roomId);

        pollVoteRepository.deleteAllByRoomId(roomId);
        pollOptionRepository.deleteAllByRoomId(roomId);
        pollRepository.deleteAllByRoomId(roomId);
    }

    private WatchingRoom getWatchingRoom(Long roomId) {
        return watchingRoomRepository.findById(roomId)
                .orElseThrow(() -> new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND));
    }

    // 투표 참여끼리는 동시에 진행하고, 진행 중인 삭제가 있으면 끝날 때까지 기다린다
    private Poll getPollForShare(Long pollId) {
        return pollRepository.findByIdForShare(pollId)
                .orElseThrow(() -> new BusinessException(PollErrorCode.POLL_NOT_FOUND));
    }

    // 진행 중인 투표 참여가 모두 끝난 뒤 삭제를 시작한다
    private Poll getPollForUpdate(Long pollId) {
        return pollRepository.findByIdForUpdate(pollId)
                .orElseThrow(() -> new BusinessException(PollErrorCode.POLL_NOT_FOUND));
    }

    private PollOption getPollOption(Poll poll, Long pollOptionId) {
        return poll.getPollOptionList().stream()
                .filter(option -> option.getId().equals(pollOptionId))
                .findFirst()
                .orElseThrow(() -> new BusinessException(PollErrorCode.INVALID_POLL_OPTION));
    }

    private void validateHost(WatchingRoom room, Long memberId, PollErrorCode errorCode) {
        if (!room.getHost().getId().equals(memberId)) {
            throw new BusinessException(errorCode);
        }
    }

    private void validateRoomNotEnded(WatchingRoom room) {
        if (room.statusAt(LocalDateTime.now(clock)) == RoomStatus.ENDED) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_ALREADY_ENDED);
        }
    }

    // 공개방은 누구나, 비공개방은 참여자만
    private void validateReadable(WatchingRoom room, Long memberId) {
        if (room.getIsPublic() || isParticipant(room, memberId)) {
            return;
        }
        throw new BusinessException(WatchingRoomErrorCode.NOT_WATCHING_ROOM_PARTICIPANT);
    }

    private void validateVotable(WatchingRoom room, Long memberId) {
        if (!isParticipant(room, memberId)) {
            throw new BusinessException(PollErrorCode.POLL_VOTE_FORBIDDEN);
        }
    }

    private void validatePollNotEnded(Poll poll) {
        if (poll.currentStatus(LocalDateTime.now(clock)) == PollStatus.ENDED) {
            throw new BusinessException(PollErrorCode.POLL_ALREADY_ENDED);
        }
    }

    private void validateNotVoted(Long pollId, Long memberId) {
        if (pollVoteRepository.existsByPollIdAndMemberId(pollId, memberId)) {
            throw new BusinessException(PollErrorCode.POLL_ALREADY_VOTED);
        }
    }

    // 참여자: 방장, 시청 기록이 있는 회원, 종료 전 방에 지금 입장해 있는 회원
    private boolean isParticipant(WatchingRoom room, Long memberId) {
        return room.isHost(memberId)
                || roomParticipantRepository.existsByRoomIdAndMemberId(room.getId(), memberId)
                || isEnteredBeforeEnd(room, memberId);
    }

    // 종료 전이고 접속 중이거나 참가 API 직후 예약 중인지
    private boolean isEnteredBeforeEnd(WatchingRoom room, Long memberId) {
        return room.statusAt(LocalDateTime.now(clock)) != RoomStatus.ENDED
                && presenceStore.isConnectedOrReserved(room.getId(), memberId);
    }

    private boolean isDuplicateVote(DataIntegrityViolationException e) {
        Throwable cause = e.getCause();
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return UK_POLL_VOTE.equalsIgnoreCase(violation.getConstraintName());
            }
            cause = cause.getCause();
        }
        return false;
    }

    private void saveVote(PollVote vote) {
        try {
            pollVoteRepository.saveAndFlush(vote);
        } catch (DataIntegrityViolationException e) {
            if (isDuplicateVote(e)) {
                throw new BusinessException(PollErrorCode.POLL_ALREADY_VOTED);
            }
            throw e;
        }
    }
}
