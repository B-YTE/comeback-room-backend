package com.comebackroom.domain.watchingroom.youtube;

// 일시적 실패 (다시 요청 시 성공할 가능성이 있는 예외)
final class YoutubeTransientException extends YoutubeApiException {
    YoutubeTransientException(String message, Throwable cause) {
        super(message, cause);
    }
}
