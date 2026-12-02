package com.example.sb15deokhugamteam1.controller;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.service.PopularBookQueryService;
import com.example.sb15deokhugamteam1.service.PopularReviewQueryService;
import com.example.sb15deokhugamteam1.service.PowerUserQueryService;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({PopularBookController.class, PopularReviewController.class, PowerUserController.class})
class DashboardControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    PopularBookQueryService popularBookQueryService;

    @MockitoBean
    PopularReviewQueryService popularReviewQueryService;

    @MockitoBean
    PowerUserQueryService powerUserQueryService;

    @ParameterizedTest
    @ValueSource(strings = {"/api/books/popular", "/api/reviews/popular", "/api/users/power"})
    @DisplayName("숫자가 아니거나 음수인 cursor는 DASHBOARD_01로 거절한다")
    void rejectsInvalidCursor(String path) throws Exception {
        for (String cursor : new String[]{"abc", "-1", "2026-13-01_5",
                "2026-12-01_", "+999999999-01-01_5", "9999999999999999999"}) {
            mvc.perform(get(path).param("cursor", cursor))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("DASHBOARD_01"));
        }
        verifyNoServiceCalls();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/books/popular", "/api/reviews/popular", "/api/users/power"})
    @DisplayName("잘못된 limit, direction, period는 400으로 거절한다")
    void rejectsInvalidParameters(String path) throws Exception {
        for (String query : new String[]{"limit=0", "limit=-1", "limit=101", "direction=WRONG",
                "period=WRONG"}) {
            mvc.perform(get(path + "?" + query)).andExpect(status().isBadRequest());
        }
        verifyNoServiceCalls();
    }

    @Test
    @DisplayName("값이 없으면 DAILY, ASC, 50건으로 조회한다")
    void usesDefaults() throws Exception {
        mvc.perform(get("/api/books/popular")).andExpect(status().isOk());
        mvc.perform(get("/api/reviews/popular")).andExpect(status().isOk());
        mvc.perform(get("/api/users/power")).andExpect(status().isOk());

        verify(popularBookQueryService)
                .getPopularBooks(eq(Period.DAILY), isNull(), isNull(), eq("ASC"), eq(50));
        verify(popularReviewQueryService)
                .getPopularReviews(eq(Period.DAILY), isNull(), isNull(), eq("ASC"), eq(50));
        verify(powerUserQueryService)
                .getPowerUsers(eq(Period.DAILY), isNull(), isNull(), eq("ASC"), eq(50));
    }

    @Test
    @DisplayName("커서의 기준일과 순위를 그대로 조회에 넘긴다")
    void passesBaseDateAndRankFromCursor() throws Exception {
        LocalDate date = LocalDate.of(2026, 11, 30);
        for (String path : new String[]{"/api/books/popular", "/api/reviews/popular",
                "/api/users/power"}) {
            mvc.perform(get(path).param("cursor", "2026-11-30_50")).andExpect(status().isOk());
        }

        verify(popularBookQueryService).getPopularBooks(Period.DAILY, date, 50L, "ASC", 50);
        verify(popularReviewQueryService).getPopularReviews(Period.DAILY, date, 50L, "ASC", 50);
        verify(powerUserQueryService).getPowerUsers(Period.DAILY, date, 50L, "ASC", 50);
    }

    private void verifyNoServiceCalls() {
        verifyNoInteractions(popularBookQueryService, popularReviewQueryService,
                powerUserQueryService);
    }
}
