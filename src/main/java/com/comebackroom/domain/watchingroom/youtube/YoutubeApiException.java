package com.comebackroom.domain.watchingroom.youtube;

class YoutubeApiException extends RuntimeException {

    YoutubeApiException(String message) {
        super(message);
    }

    YoutubeApiException(String message, Throwable cause) {
        super(message, cause);
    }

}
