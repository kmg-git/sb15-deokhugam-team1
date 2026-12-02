package com.example.sb15deokhugamteam1.controller;

import com.example.sb15deokhugamteam1.exception.dashboard.InvalidCursorException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "기준일_순위"(예: 2026-12-01_50) 커서를 변환한다. 비어 있으면 첫 페이지, 순위만 있으면 최신 기준일을 쓴다.
 */
final class RankCursorParser {

    private static final Pattern FORMAT =
            Pattern.compile("(?:([0-9]{4}-[0-9]{2}-[0-9]{2})_)?([0-9]{1,18})");

    private RankCursorParser() {
    }

    record RankCursor(LocalDate baseDate, Long rank) {

    }

    static RankCursor parse(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return new RankCursor(null, null);
        }
        Matcher matcher = FORMAT.matcher(cursor.trim());
        if (!matcher.matches()) {
            throw new InvalidCursorException(cursor);
        }
        try {
            LocalDate baseDate =
                    matcher.group(1) == null ? null : LocalDate.parse(matcher.group(1));
            return new RankCursor(baseDate, Long.valueOf(matcher.group(2)));
        } catch (DateTimeException e) {
            throw new InvalidCursorException(cursor);
        }
    }
}
