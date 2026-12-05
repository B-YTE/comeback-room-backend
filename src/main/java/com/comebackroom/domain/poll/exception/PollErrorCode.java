package com.comebackroom.domain.poll.exception;

import com.comebackroom.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum PollErrorCode implements ErrorCode {

    POLL_CREATE_FORBIDDEN(HttpStatus.FORBIDDEN, "방장만 투표를 생성할 수 있습니다."),
    POLL_DELETE_FORBIDDEN(HttpStatus.FORBIDDEN, "방장만 투표를 삭제할 수 있습니다."),
    POLL_ALREADY_ENDED(HttpStatus.CONFLICT, "이미 마감된 투표입니다."),
    POLL_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 투표입니다."),
    INVALID_POLL_OPTION(HttpStatus.BAD_REQUEST, "해당 투표의 선택지가 아닙니다."),
    POLL_VOTE_FORBIDDEN(HttpStatus.FORBIDDEN, "시청방 참여자만 투표할 수 있습니다."),
    POLL_ALREADY_VOTED(HttpStatus.CONFLICT, "이미 참여한 투표입니다.")
    ;

    private final HttpStatus httpStatus;
    private final String message;
}
