package com.example.sb15deokhugamteam1.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.entity.Book;
import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.entity.PopularBook;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(PostgresTestConfig.class)
@Transactional
class PopularBookRepositoryTest {

    @Autowired
    private EntityManager em;

    @Autowired
    private PopularBookRepository popularBookRepository;

    @Test
    @DisplayName("저장 시 BaseEntity의 UUID id와 Instant createdAt이 포함된 엔티티를 반환한다")
    void save_returnsSavedEntityWithIdAndCreatedAt() {
        // given
        UUID bookId = UUID.randomUUID();
        PopularBook popularBook = createPopularBook(
                bookId,
                "클린 코드",
                Period.DAILY,
                LocalDate.of(2026, 11, 24),
                1L,
                98.5
        );

        // when
        PopularBook saved = popularBookRepository.saveAndFlush(popularBook);

        // then
        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getBookId()).isEqualTo(bookId);
    }

    @Test
    @DisplayName("period, baseDate, bookId로 단건 조회 및 존재 여부를 확인할 수 있다")
    void findAndExistsByUniqueKey_returnsExpectedResult() {
        // given
        LocalDate baseDate = LocalDate.of(2026, 11, 24);
        UUID bookId = UUID.randomUUID();
        UUID missingBookId = UUID.randomUUID();
        PopularBook popularBook = createPopularBook(bookId, "오브젝트", Period.WEEKLY, baseDate, 1L,
                90.0);

        popularBookRepository.saveAndFlush(popularBook);

        // when
        Optional<PopularBook> found = popularBookRepository.findByPeriodAndBaseDateAndBookId(
                Period.WEEKLY, baseDate, bookId
        );
        boolean exists = popularBookRepository.existsByPeriodAndBaseDateAndBookId(
                Period.WEEKLY, baseDate, bookId
        );
        boolean notExists = popularBookRepository.existsByPeriodAndBaseDateAndBookId(
                Period.WEEKLY, baseDate, missingBookId
        );

        // then
        assertThat(found).isPresent();
        assertThat(found.get().getBookId()).isEqualTo(bookId);
        assertThat(exists).isTrue();
        assertThat(notExists).isFalse();
    }

    @Test
    @DisplayName("커서 유무에 따라 rank 오름차순 페이지를 반환한다")
    void findRankingWithCursor_returnsOrderedPage() {
        // given
        LocalDate baseDate = LocalDate.of(2026, 11, 24);
        Pageable firstPageable = PageRequest.of(0, 2);
        Pageable secondPageable = PageRequest.of(0, 2);

        PopularBook book1 = createPopularBook(savedId(), "도서1", Period.DAILY, baseDate, 1L,
                95.0);
        PopularBook book2 = createPopularBook(savedId(), "도서2", Period.DAILY, baseDate, 2L,
                85.0);
        PopularBook book3 = createPopularBook(savedId(), "도서3", Period.DAILY, baseDate, 3L,
                75.0);

        popularBookRepository.saveAllAndFlush(List.of(book1, book2, book3));

        // when
        List<PopularBook> firstPage = popularBookRepository.findRankingWithCursorAsc(
                Period.DAILY, baseDate, null, firstPageable
        );
        List<PopularBook> nextPage = popularBookRepository.findRankingWithCursorAsc(
                Period.DAILY, baseDate, 2L, secondPageable
        );

        // then
        assertThat(firstPage).extracting(PopularBook::getRank).containsExactly(1L, 2L);
        assertThat(nextPage).extracting(PopularBook::getRank).containsExactly(3L);
    }

    @Test
    @DisplayName("유니크 키 중복 저장 시 DataIntegrityViolationException이 발생한다")
    void save_duplicateUniqueKey_throwsDataIntegrityViolationException() {
        // given
        LocalDate baseDate = LocalDate.of(2026, 11, 24);
        UUID bookId = UUID.randomUUID();
        popularBookRepository.saveAndFlush(createPopularBook(bookId, "도서1 중복", Period.DAILY, baseDate, 1L,
                80.0));
        PopularBook duplicate = createPopularBook(bookId, "도서1 중복", Period.DAILY, baseDate, 2L,
                80.0);

        // when & then
        assertThatThrownBy(() -> popularBookRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("특정 period와 baseDate의 데이터를 순위순 조회하고 일괄 삭제할 수 있다")
    void findAllAndDeleteByPeriodAndBaseDate_worksAsExpected() {
        // given
        LocalDate baseDate = LocalDate.of(2026, 11, 24);
        PopularBook book1 = createPopularBook(UUID.randomUUID(), "도서1", Period.MONTHLY, baseDate,
                1L, 90.0);
        PopularBook book2 = createPopularBook(UUID.randomUUID(), "도서2", Period.MONTHLY, baseDate,
                2L, 80.0);

        popularBookRepository.saveAllAndFlush(List.of(book1, book2));

        // when
        List<PopularBook> ordered = popularBookRepository.findAllByPeriodAndBaseDateOrderByRankAsc(
                Period.MONTHLY, baseDate
        );
        popularBookRepository.deleteAllByPeriodAndBaseDate(Period.MONTHLY, baseDate);

        // then
        assertThat(ordered).extracting(PopularBook::getRank).containsExactly(1L, 2L);
        assertThat(popularBookRepository.findAllByPeriodAndBaseDateOrderByRankAsc(
                Period.MONTHLY, baseDate))
                .isEmpty();
    }

    // 테스트용 PopularBook 생성 헬퍼 메서드
    private PopularBook createPopularBook(
            UUID bookId,
            String title,
            Period period,
            LocalDate baseDate,
            Long rank,
            Double score
    ) {
        return PopularBook.builder()
                .bookId(bookId)
                .title(title)
                .author("작성자")
                .thumbnailUrl("https://example.com/book.png")
                .period(period)
                .baseDate(baseDate)
                .rank(rank)
                .score(score)
                .reviewCount(12L)
                .rating(4.8)
                .build();
    }

    // 원본이 있어야 순위 조회에 나온다
    private UUID savedId() {
        Book book = new Book("제목", "저자", "설명", "출판사",
                LocalDate.of(2026, 1, 1), null, null);
        em.persist(book);
        return book.getId();
    }
}
