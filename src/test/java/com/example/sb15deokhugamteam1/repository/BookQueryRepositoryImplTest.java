package com.example.sb15deokhugamteam1.repository;

import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.dto.request.BookSearchCondition;
import com.example.sb15deokhugamteam1.dto.request.BookSortField;
import com.example.sb15deokhugamteam1.entity.Book;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(PostgresTestConfig.class)
@Transactional
class BookQueryRepositoryImplTest {

    private static final Instant T1 = Instant.parse("2026-11-26T01:00:00Z");
    private static final Instant T2 = Instant.parse("2026-11-26T02:00:00Z");
    private static final Instant T3 = Instant.parse("2026-11-26T03:00:00Z");
    private static final LocalDate DATE = LocalDate.of(2026, 1, 1);
    private static final int LIMIT = 10;

    @Autowired
    BookRepository bookRepository;

    @Autowired
    EntityManager em;

    @Nested
    @DisplayName("검색어")
    class Keyword {

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "   "})
        @DisplayName("검색어가 없으면 삭제되지 않은 책을 모두 조회한다")
        void blankKeywordFindsAllActiveBooks(String keyword) {
            save("Alpha", "저자", null, T1);
            save("Bravo", "저자", null, T2);
            softDelete(save("Charlie", "저자", null, T3));

            assertThat(searchTitles(keyword)).containsExactly("Alpha", "Bravo");
            assertThat(bookRepository.countByKeyword(keyword)).isEqualTo(2);
        }

        @Test
        @DisplayName("제목 일부로 찾고, 대소문자와 앞뒤 공백은 무시한다")
        void matchesTitle() {
            save("Clean Code", "저자", null, T1);
            save("Refactoring", "저자", null, T2);

            assertThat(searchTitles("  cLEAN ")).containsExactly("Clean Code");
            assertThat(bookRepository.countByKeyword("  cLEAN ")).isEqualTo(1);
        }

        @Test
        @DisplayName("저자 일부로 찾고, 대소문자는 무시한다")
        void matchesAuthor() {
            save("Alpha", "Robert Martin", null, T1);
            save("Bravo", "Martin Fowler", null, T2);

            assertThat(searchTitles("FOWLER")).containsExactly("Bravo");
        }

        @ParameterizedTest
        @ValueSource(strings = {"9788966260959", "66260", "978-89-6626-095-9", "978 89 6626 095 9"})
        @DisplayName("ISBN 일부로 찾고, 검색어의 하이픈과 공백은 무시한다")
        void matchesIsbn(String keyword) {
            save("Alpha", "저자", "9788966260959", T1);
            save("Bravo", "저자", "9791162241844", T2);
            save("Charlie", "저자", null, T3);

            assertThat(searchTitles(keyword)).containsExactly("Alpha");
        }

        @ParameterizedTest
        @ValueSource(strings = {"%", "_", "\\"})
        @DisplayName("LIKE 특수문자는 글자 그대로 찾는다")
        void escapesLikeWildcards(String special) {
            String expected = "Bravo " + special + " title";
            save("Alpha title", "저자", "9788966260959", T1);
            save(expected, "저자", null, T2);

            assertThat(searchTitles(special)).containsExactly(expected);
            assertThat(bookRepository.countByKeyword(special)).isEqualTo(1);
        }

        @Test
        @DisplayName("검색어에 맞아도 삭제된 책은 제외한다")
        void excludesDeletedBooks() {
            softDelete(save("Clean Code", "저자", null, T1));
            save("Clean Architecture", "저자", null, T2);

            assertThat(searchTitles("clean")).containsExactly("Clean Architecture");
            assertThat(bookRepository.countByKeyword("clean")).isEqualTo(1);
        }

        @Test
        @DisplayName("일치하는 책이 없으면 빈 목록과 0을 돌려준다")
        void returnsEmptyWhenNothingMatches() {
            save("Alpha", "저자", null, T1);

            assertThat(searchTitles("없는 책")).isEmpty();
            assertThat(bookRepository.countByKeyword("없는 책")).isZero();
        }
    }

    @Nested
    @DisplayName("정렬")
    class Sorting {

        @ParameterizedTest
        @EnumSource(BookSortField.class)
        @DisplayName("모든 정렬 기준을 오름차순·내림차순으로 정렬한다")
        void sortsByEachField(BookSortField field) {
            // 생성 시각 순서와 정렬 값 순서를 다르게 두어 정렬 기준이 실제로 쓰이는지 확인
            saveRanked("Bravo", 2, T1);
            saveRanked("Charlie", 3, T2);
            saveRanked("Alpha", 1, T3);

            assertThat(titles(search(field, Sort.Direction.ASC, null, null, LIMIT)))
                    .containsExactly("Alpha", "Bravo", "Charlie");
            assertThat(titles(search(field, Sort.Direction.DESC, null, null, LIMIT)))
                    .containsExactly("Charlie", "Bravo", "Alpha");
        }

        @Test
        @DisplayName("정렬 값이 같으면 생성 시각을 같은 방향으로 정렬한다")
        void breaksTiesByCreatedAt() {
            save("same", "둘째", null, T2);
            save("same", "첫째", null, T1);
            save("same", "셋째", null, T3);

            assertThat(search(BookSortField.TITLE, Sort.Direction.ASC, null, null, LIMIT))
                    .extracting(Book::getAuthor).containsExactly("첫째", "둘째", "셋째");
            assertThat(search(BookSortField.TITLE, Sort.Direction.DESC, null, null, LIMIT))
                    .extracting(Book::getAuthor).containsExactly("셋째", "둘째", "첫째");
        }
    }

    @Nested
    @DisplayName("커서 페이지")
    class CursorPage {

        @Test
        @DisplayName("다음 페이지가 있는지 알 수 있게 limit보다 하나 더 조회한다")
        void fetchesOneMoreThanLimit() {
            save("Alpha", "저자", null, T1);
            save("Bravo", "저자", null, T2);
            save("Charlie", "저자", null, T3);

            assertThat(titles(search(BookSortField.TITLE, Sort.Direction.ASC, null, null, 1)))
                    .containsExactly("Alpha", "Bravo");
        }

        @ParameterizedTest
        @EnumSource(BookSortField.class)
        @DisplayName("모든 정렬 기준에서 커서 뒤의 책만 조회한다")
        void continuesAfterCursor(BookSortField field) {
            // 생성 시각만 비교하면 틀린 결과가 나오도록 정렬 값과 반대로 둔다
            saveRanked("Alpha", 1, T3);
            Book middle = saveRanked("Bravo", 2, T2);
            saveRanked("Charlie", 3, T1);
            Object cursor = sortValue(middle, field);

            assertThat(titles(search(field, Sort.Direction.ASC, cursor, T2, LIMIT)))
                    .containsExactly("Charlie");
            assertThat(titles(search(field, Sort.Direction.DESC, cursor, T2, LIMIT)))
                    .containsExactly("Alpha");
        }

        @Test
        @DisplayName("정렬 값이 커서와 같으면 생성 시각으로 이어서 조회한다")
        void continuesByCreatedAtWhenSortValueIsSame() {
            save("same", "첫째", null, T1);
            save("same", "둘째", null, T2);
            save("same", "셋째", null, T3);

            assertThat(search(BookSortField.TITLE, Sort.Direction.ASC, "same", T2, LIMIT))
                    .extracting(Book::getAuthor).containsExactly("셋째");
            assertThat(search(BookSortField.TITLE, Sort.Direction.DESC, "same", T2, LIMIT))
                    .extracting(Book::getAuthor).containsExactly("첫째");
        }

        @Test
        @DisplayName("커서 뒤의 책이라도 검색어와 삭제 조건을 함께 적용한다")
        void appliesKeywordAndDeletedConditionWithCursor() {
            save("Clean A", "저자", null, T1);
            save("Clean B", "저자", null, T2);
            softDelete(save("Clean C", "저자", null, T3));
            save("Other", "저자", null, T3);

            List<Book> books = bookRepository.search(new BookSearchCondition(
                    "clean", BookSortField.TITLE, Sort.Direction.ASC, "Clean A", T1, LIMIT), "Clean A");

            assertThat(titles(books)).containsExactly("Clean B");
            // 전체 개수는 커서와 상관없이 검색어에 맞는 책 전부를 센다
            assertThat(bookRepository.countByKeyword("clean")).isEqualTo(2);
        }
    }

    private List<String> searchTitles(String keyword) {
        return titles(bookRepository.search(new BookSearchCondition(
                keyword, BookSortField.TITLE, Sort.Direction.ASC, null, null, LIMIT), null));
    }

    private List<Book> search(BookSortField field, Sort.Direction direction,
                              Object cursor, Instant after, int limit) {
        String rawCursor = cursor == null ? null : cursor.toString();
        return bookRepository.search(
                new BookSearchCondition(null, field, direction, rawCursor, after, limit), cursor);
    }

    private static List<String> titles(List<Book> books) {
        return books.stream().map(Book::getTitle).toList();
    }

    private static Object sortValue(Book book, BookSortField field) {
        return switch (field) {
            case TITLE -> book.getTitle();
            case PUBLISHED_DATE -> book.getPublishedDate();
            case RATING -> book.getRating();
            case REVIEW_COUNT -> book.getReviewCount();
        };
    }

    private Book save(String title, String author, String isbn, Instant createdAt) {
        return save(title, author, isbn, 0, createdAt);
    }

    private Book saveRanked(String title, int rank, Instant createdAt) {
        return save(title, "저자", null, rank, createdAt);
    }

    // 생성 시각과 리뷰 집계는 엔티티로 바꿀 수 없어서, 저장 후 테이블을 직접 바꾼다
    private Book save(String title, String author, String isbn, int rank, Instant createdAt) {
        Book book = bookRepository.saveAndFlush(
                new Book(title, author, "설명", "출판사", DATE.plusDays(rank), isbn, null));
        em.createNativeQuery("""
                        update books
                           set created_at = :createdAt, review_count = :rank, rating = :rating
                         where id = :id
                        """)
                .setParameter("createdAt", createdAt)
                .setParameter("rank", rank)
                .setParameter("rating", (double) rank)
                .setParameter("id", book.getId())
                .executeUpdate();
        em.clear();
        return bookRepository.findById(book.getId()).orElseThrow();
    }

    private void softDelete(Book book) {
        book.softDelete(T3);
        bookRepository.saveAndFlush(book);
        em.clear();
    }
}
