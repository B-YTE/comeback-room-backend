package com.comebackroom.domain.watchingroom.youtube;

import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.comebackroom.domain.watchingroom.youtube.YoutubeVideoListResponse.Item;
import com.comebackroom.domain.watchingroom.youtube.YoutubeVideoListResponse.Thumbnail;


@Slf4j
@Component
@RequiredArgsConstructor
public class YoutubeVideoResolver {

    private final YoutubeApiClient youtubeApiClient;

    private static final String PRIVACY_PUBLIC = "public";
    private static final String LIVE_NONE = "none";
    private static final List<String> THUMBNAIL_PRIORITY = List.of("maxres", "standard", "high", "medium", "default");

    private static final Pattern VIDEO_ID_PATTERN = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Set<String> YOUTUBE_HOSTS = Set.of("youtube.com", "www.youtube.com", "m.youtube.com");
    private static final String SHORT_LINK_HOST = "youtu.be";


    public VideoInfo resolve(String youtubeUrl) {
        String videoId = extractVideoId(youtubeUrl);
        YoutubeVideoListResponse response = fetch(videoId);
        Item item = selectItem(response);
        validateRequiredFields(item);
        validatePlayable(item);
        return toVideoInfo(item);
    }


    private YoutubeVideoListResponse fetch(String video) {
        try {
            return youtubeApiClient.fetchVideo(video);
        } catch (YoutubeApiException e) {
            throw new BusinessException(WatchingRoomErrorCode.YOUTUBE_API_ERROR);
        }
    }

    private Item selectItem(YoutubeVideoListResponse response) {
        List<Item> items = response.items();
        if (items == null) {
            log.error("YouTube 응답에 items 가 없습니다.");
            throw new BusinessException(WatchingRoomErrorCode.YOUTUBE_API_ERROR);
        }
        if (items.isEmpty()) { // items가 빈 목록 -> 영상 없음 / 접근 불가
            throw new BusinessException(WatchingRoomErrorCode.INVALID_YOUTUBE_URL);
        }
        return items.getFirst();
    }

    private void validateRequiredFields(Item item) {
        if (item == null
                || item.status() == null
                || item.snippet() == null
                || item.contentDetails() == null
                || item.snippet().title() == null
                || item.snippet().thumbnails() == null
                || item.contentDetails().duration() == null) {
            log.error("YouTube 응답에 필수 값이 없습니다. item={}", item);
            throw new BusinessException(WatchingRoomErrorCode.YOUTUBE_API_ERROR);
        }
    }

    private void validatePlayable(Item item) {
        boolean playable = Boolean.TRUE.equals(item.status().embeddable())                       // 임베드 가능
                && PRIVACY_PUBLIC.equals(item.status().privacyStatus())                         // 공개 영상
                && LIVE_NONE.equals(item.snippet().liveBroadcastContent());                     // 라이브/예정 아님
        if (!playable) {
            throw new BusinessException(WatchingRoomErrorCode.INVALID_YOUTUBE_URL);
        }
    }

    private VideoInfo toVideoInfo(Item item) {
        String title = item.snippet().title();
        String thumbnailUrl = selectThumbnailUrl(item.snippet().thumbnails());
        int durationSeconds = parseDurationSeconds(item.contentDetails().duration());
        return new VideoInfo(title, thumbnailUrl, durationSeconds);
    }

    // 우선순위(maxres -> standard -> high -> medium -> default)대로 있는 첫 썸네일 주소 사용
    private String selectThumbnailUrl(Map<String, Thumbnail> thumbnails) {
        for (String size : THUMBNAIL_PRIORITY) {
            Thumbnail thumbnail = thumbnails.get(size);
            if (thumbnail != null && thumbnail.url() != null) {
                return thumbnail.url();
            }
        }
        log.error("YouTube 응답에 사용할 수 있는 썸네일이 없습니다. sizes={}", thumbnails.keySet());
        throw new BusinessException(WatchingRoomErrorCode.YOUTUBE_API_ERROR);
    }

    private int parseDurationSeconds(String isoDuration) {
        try {
            return Math.toIntExact(Duration.parse(isoDuration).getSeconds());
        } catch (DateTimeParseException | ArithmeticException e) {
            log.error("YouTube 응답의 영상 길이를 읽을 수 없습니다. duration={}", isoDuration);
            throw new BusinessException(WatchingRoomErrorCode.YOUTUBE_API_ERROR);
        }
    }


    // 주소에서 영상 id 추출
    // https :// www.youtube.com  /watch  ? v=ive00000001&t=30s
    // scheme        host          path        query
    private String extractVideoId(String url) {
        URI uri = toUri(url);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath();

        String candidate = null;
        if (SHORT_LINK_HOST.equals(host)) {
            candidate = pathSegment(path, 1);
        } else if (YOUTUBE_HOSTS.contains(host)) {
            if (path.equals("/watch")) {
                candidate = queryValue(uri.getQuery(), "v");
            } else if (path.startsWith("/shorts/")) {
                candidate = pathSegment(path, 2);
            }
        }

        if (candidate == null || !VIDEO_ID_PATTERN.matcher(candidate).matches()) {
            throw new BusinessException(WatchingRoomErrorCode.INVALID_YOUTUBE_URL);
        }
        return candidate;
    }

    private URI toUri(String url) {
        if (url == null || url.isBlank()) {
            throw new BusinessException(WatchingRoomErrorCode.INVALID_YOUTUBE_URL);
        }
        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
                throw new BusinessException(WatchingRoomErrorCode.INVALID_YOUTUBE_URL);
            }
            return uri;
        } catch (URISyntaxException e) {
            throw new BusinessException(WatchingRoomErrorCode.INVALID_YOUTUBE_URL);
        }
    }

    private String pathSegment(String path, int index) {
        String[] parts = path.split("/");
        return parts.length > index ? parts[index] : null;
    }

    private String queryValue(String query, String key) {
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && kv[0].equals(key)) {
                return kv[1];
            }
        }
        return null;
    }


}
