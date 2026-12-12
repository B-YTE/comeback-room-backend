package com.comebackroom.domain.watchingroom.dto.request;

import com.comebackroom.domain.watchingroom.enums.RoomSort;
import com.comebackroom.domain.watchingroom.enums.RoomStatusFilter;
import com.comebackroom.domain.watchingroom.enums.RoomVisibilityFilter;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record WatchingRoomListRequest(
        RoomSort sort,
        RoomStatusFilter status,
        RoomVisibilityFilter visibility,
        @Size(max = 50) String keyword,
        @Min(0) @Max(1000) Integer page,
        @Min(1) @Max(100) Integer size
) {
    public WatchingRoomListRequest {
        sort = sort == null ? RoomSort.LATEST : sort;
        status = status == null ? RoomStatusFilter.ALL : status;
        visibility = visibility == null ? RoomVisibilityFilter.ALL : visibility;
        keyword = keyword == null || keyword.isBlank() ? null : keyword.strip();
        page = page == null ? 0 : page;
        size = size == null ? 50 : size;
    }
}
