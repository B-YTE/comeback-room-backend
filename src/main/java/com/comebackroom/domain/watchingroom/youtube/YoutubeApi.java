package com.comebackroom.domain.watchingroom.youtube;

import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;

interface YoutubeApi {
    @GetExchange("/videos")
    YoutubeVideoListResponse getVideos(
            @RequestParam("part") String part,
            @RequestParam("id") String id,
            @RequestHeader("x-goog-api-key") String key
    );
}
