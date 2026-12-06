package com.comebackroom.domain.watchingroom.youtube;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record YoutubeVideoListResponse(List<Item> items) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Item(
            Snippet snippet,
            ContentDetails contentDetails,
            Status status
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Snippet(
            String title,
            Map<String, Thumbnail> thumbnails,
            String liveBroadcastContent
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Thumbnail(String url) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ContentDetails(String duration) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Status(Boolean embeddable, String privacyStatus) {}

}
