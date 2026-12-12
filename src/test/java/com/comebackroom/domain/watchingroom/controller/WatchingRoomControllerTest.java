package com.comebackroom.domain.watchingroom.controller;

import com.comebackroom.domain.watchingroom.dto.request.WatchingRoomListRequest;
import com.comebackroom.domain.watchingroom.dto.response.WatchingRoomListResponse;
import com.comebackroom.domain.watchingroom.enums.RoomSort;
import com.comebackroom.domain.watchingroom.enums.RoomStatusFilter;
import com.comebackroom.domain.watchingroom.enums.RoomVisibilityFilter;
import com.comebackroom.domain.watchingroom.service.WatchingRoomService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc(addFilters = false)
@WebMvcTest(controllers = WatchingRoomController.class)
public class WatchingRoomControllerTest {

    private static final String ROOMS_URL = "/api/v1/watching-rooms";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WatchingRoomService roomService;

    @Test
    @DisplayName("파라미터 없이 요청하면 기본값으로 서비스에 전달하고 200을 반환한다")
    void noParams_passesDefaultsAndReturnsOk() throws Exception {
        // given
        given(roomService.getRooms(any())).willReturn(WatchingRoomListResponse.of(
                LocalDateTime.of(2026, 12, 1, 21, 0), 0, 0, List.of(), 0, 50, false));

        // when
        mockMvc.perform(get(ROOMS_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("WATCHING_ROOM_LIST_RETRIEVED"))
                .andExpect(jsonPath("$.data.rooms.length()").value(0));

        // then
        then(roomService).should().getRooms(new WatchingRoomListRequest(
                RoomSort.LATEST, RoomStatusFilter.ALL, RoomVisibilityFilter.ALL, null, 0, 50));
    }

    @Test
    @DisplayName("쿼리 파라미터는 요청 객체로 바인딩되고, 키워드의 앞뒤 공백은 제거된다")
    void allParams_areBoundToRequest() throws Exception {
        // given
        given(roomService.getRooms(any())).willReturn(WatchingRoomListResponse.of(
                LocalDateTime.of(2026, 12, 1, 21, 0), 0, 0, List.of(), 2, 20, false));

        // when
        mockMvc.perform(get(ROOMS_URL)
                        .param("sort", "PARTICIPANT")
                        .param("status", "LIVE")
                        .param("visibility", "PRIVATE")
                        .param("keyword", " ive ")
                        .param("page", "2")
                        .param("size", "20"))
                .andExpect(status().isOk());

        // then
        then(roomService).should().getRooms(new WatchingRoomListRequest(
                RoomSort.PARTICIPANT, RoomStatusFilter.LIVE, RoomVisibilityFilter.PRIVATE, "ive", 2, 20));
    }

    @ParameterizedTest
    @MethodSource("invalidQueries")
    @DisplayName("잘못된 쿼리 파라미터는 400을 반환하고 서비스를 호출하지 않는다")
    void invalidQuery_returnsBadRequestWithoutCallingService(String query) throws Exception {
        // when & then
        mockMvc.perform(get(ROOMS_URL + "?" + query))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        then(roomService).shouldHaveNoInteractions();
    }

    // === given ===

    private static Stream<String> invalidQueries() {
        return Stream.of(
                "sort=ABC", "status=ABC", "visibility=ABC",
                "page=-1", "page=1001", "page=abc",
                "size=0", "size=101", "size=abc",
                "keyword=" + "a".repeat(51)
        );
    }
}