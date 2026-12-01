package com.example.sb15deokhugamteam1.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.entity.BaseEntity;
import com.example.sb15deokhugamteam1.entity.Book;
import com.example.sb15deokhugamteam1.entity.Comment;
import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.entity.PopularBook;
import com.example.sb15deokhugamteam1.entity.PopularReview;
import com.example.sb15deokhugamteam1.entity.PowerUser;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.ReviewLike;
import com.example.sb15deokhugamteam1.entity.User;
import com.example.sb15deokhugamteam1.event.PopularReviewRankedEvent;
import com.example.sb15deokhugamteam1.repository.PopularBookRepository;
import com.example.sb15deokhugamteam1.repository.PopularReviewRepository;
import com.example.sb15deokhugamteam1.repository.PowerUserRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/** 집계 쿼리를 실제 PostgreSQL에서 검증한다. (Docker 필요) */
@SpringBootTest
@Import(PostgresTestConfig.class)
@Transactional
@RecordApplicationEvents
class DashboardAggregationIntegrationTest {

    // schema.sql이 password를 60자 이상으로 검사한다.
    private static final String HASH = "$2a$10$" + "a".repeat(53);
    private static final Offset<Double> EPS = Offset.offset(1e-9);
    private static final LocalDate BASE_DATE = LocalDate.of(2026, 11, 30);
    private static final Instant END = BASE_DATE.atStartOfDay(ZoneId.of("Asia/Seoul")).toInstant();
    private static final Instant YESTERDAY = END.minusSeconds(3600);
    private static final Instant LONG_AGO = END.minusSeconds(3600L * 24 * 100);

    @Autowired
    DashboardAggregationService aggregationService;

    @Autowired
    PopularBookQueryService queryService;

    @Autowired
    PopularBookRepository popularBookRepository;

    @Autowired
    PopularReviewRepository popularReviewRepository;

    @Autowired
    PowerUserRepository powerUserRepository;

    @Autowired
    ApplicationEvents events;

    @Autowired
    EntityManager em;

    @ParameterizedTest
    @EnumSource(Period.class)
    @DisplayName("모든 기간에서 도서·리뷰·유저 점수를 집계한다")
    void aggregatesEveryPeriod(Period period) {
        User author = user("author");
        User reader = user("reader");
        Review review = review(book(), author, 4, YESTERDAY);
        like(review, reader, YESTERDAY);
        comment(review, reader, YESTERDAY);

        aggregate(period);

        PopularBook book = books(period).get(0);
        assertThat(book.getReviewCount()).isEqualTo(1);
        assertThat(book.getScore()).isCloseTo(0.4 + 4 * 0.6, EPS);

        PopularReview popular = reviews(period).get(0);
        assertThat(popular.getReviewId()).isEqualTo(review.getId());
        assertThat(popular.getScore()).isCloseTo(0.3 + 0.7, EPS);

        assertThat(users(period)).extracting(PowerUser::getNickname)
                .containsExactly("author", "reader");
        assertThat(users(period).get(0).getScore()).isCloseTo(1.0 * 0.5, EPS);
        assertThat(users(period).get(1).getScore()).isCloseTo(0.2 + 0.3, EPS);
    }

    @Test
    @DisplayName("시작 시각은 포함하고 기준일 자정은 제외한다")
    void appliesPeriodBoundary() {
        User author = user("author");
        Review first = review(book(), author, 5, END.minusSeconds(3600L * 24));
        review(book(), author, 5, END.minusSeconds(3600L * 24 + 1));
        review(book(), author, 5, END);

        aggregate(Period.DAILY);

        assertThat(books(Period.DAILY)).extracting(PopularBook::getBookId)
                .containsExactly(first.getBook().getId());
    }

    @Test
    @DisplayName("역대 집계도 기준일 자정 이후 데이터는 제외한다")
    void allTimeExcludesDataAfterBaseDate() {
        User author = user("author");
        Review old = review(book(), author, 5, LONG_AGO);
        review(book(), author, 5, END);

        aggregate(Period.ALL_TIME);

        assertThat(books(Period.ALL_TIME)).extracting(PopularBook::getBookId)
                .containsExactly(old.getBook().getId());
    }

    @Test
    @DisplayName("오래전에 쓴 리뷰도 기간 안에 반응이 있으면 인기 리뷰에 들어간다")
    void oldReviewWithRecentActivityIsRanked() {
        User author = user("author");
        Review old = review(book(), author, 5, LONG_AGO);
        Review noActivity = review(book(), author, 5, YESTERDAY);
        like(old, user("reader"), YESTERDAY);
        like(noActivity, user("past"), LONG_AGO);

        aggregate(Period.DAILY);

        assertThat(reviews(Period.DAILY)).extracting(PopularReview::getReviewId)
                .containsExactly(old.getId());
    }

    @Test
    @DisplayName("논리 삭제된 리뷰는 인기 도서·파워 유저 점수에 포함하고 인기 리뷰 목록에서는 뺀다")
    void deletedReviewCountsTowardBookAndUser() {
        User author = user("author");
        Review deleted = review(book(), author, 5, YESTERDAY);
        like(deleted, user("reader"), YESTERDAY);
        softDelete("reviews", deleted);

        aggregate(Period.DAILY);

        assertThat(books(Period.DAILY)).extracting(PopularBook::getReviewCount).containsExactly(1L);
        assertThat(reviews(Period.DAILY)).isEmpty();
        assertThat(users(Period.DAILY)).extracting(PowerUser::getNickname)
                .containsExactly("reader", "author");
        assertThat(users(Period.DAILY).get(0).getScore()).isCloseTo(0.2, EPS);
        assertThat(users(Period.DAILY).get(1).getScore()).isCloseTo(0.15, EPS);
    }

    @Test
    @DisplayName("논리 삭제된 댓글은 인기 리뷰·파워 유저 점수에 포함한다")
    void deletedCommentCounts() {
        Review review = review(book(), user("author"), 5, LONG_AGO);
        softDelete("comments", comment(review, user("reader"), YESTERDAY));

        aggregate(Period.DAILY);

        assertThat(reviews(Period.DAILY)).extracting(PopularReview::getCommentCount)
                .containsExactly(1L);
        assertThat(users(Period.DAILY)).extracting(PowerUser::getNickname)
                .containsExactly("reader");
    }

    @Test
    @DisplayName("같은 기준일을 다시 집계하면 기존 결과를 바꾸고 중복해서 쌓지 않는다")
    void reaggregationReplacesSnapshot() {
        Review review = review(book(), user("author"), 5, YESTERDAY);
        like(review, user("reader"), YESTERDAY);

        aggregate(Period.DAILY);
        aggregate(Period.DAILY);

        assertThat(books(Period.DAILY)).hasSize(1);
        assertThat(reviews(Period.DAILY)).hasSize(1);
        assertThat(users(Period.DAILY)).hasSize(2);
    }

    @Test
    @DisplayName("조회의 totalElements는 현재 페이지가 아니라 전체 개수를 돌려준다")
    void returnsTotalElements() {
        User author = user("author");
        review(book(), author, 5, YESTERDAY);
        review(book(), author, 4, YESTERDAY);
        review(book(), author, 3, YESTERDAY);
        aggregate(Period.DAILY);

        var page = queryService.getPopularBooks(Period.DAILY, BASE_DATE, null, "ASC", 2);

        assertThat(page.content()).hasSize(2);
        assertThat(page.hasNext()).isTrue();
        assertThat(page.totalElements()).isEqualTo(3);
    }

    @Test
    @DisplayName("같은 사용자가 같은 책에 리뷰를 지우고 다시 써도 마지막 리뷰 한 번만 센다")
    void countsOnlyLatestReviewPerUser() {
        User author = user("author");
        Book book = book();
        softDelete("reviews", review(book, author, 5, YESTERDAY.minusSeconds(20)));
        softDelete("reviews", review(book, author, 5, YESTERDAY.minusSeconds(10)));
        review(book, author, 2, YESTERDAY);
        review(book, user("other"), 4, YESTERDAY);

        aggregate(Period.DAILY);

        assertThat(books(Period.DAILY).get(0).getReviewCount()).isEqualTo(2);
        assertThat(books(Period.DAILY).get(0).getRating()).isCloseTo(3.0, EPS);
    }

    @Test
    @DisplayName("집계 후 삭제된 대상은 조회와 개수에서 빼고, 다음 집계 때 순위 테이블에서도 지운다")
    void hidesAndPurgesDeletedTargets() {
        User author = user("author");
        User reader = user("reader");
        Review first = review(book(), author, 5, YESTERDAY);
        Review second = review(book(), author, 4, YESTERDAY);
        like(first, reader, YESTERDAY);
        like(second, reader, YESTERDAY);
        aggregate(Period.DAILY);

        softDelete("books", first.getBook());
        softDelete("users", reader);
        assertThat(popularBookRepository.countByPeriodAndBaseDate(Period.DAILY, BASE_DATE)).isEqualTo(1);
        assertThat(popularReviewRepository.countByPeriodAndBaseDate(Period.DAILY, BASE_DATE)).isEqualTo(1);
        assertThat(powerUserRepository.countByPeriodAndBaseDate(Period.DAILY, BASE_DATE)).isEqualTo(1);
        assertThat(popularReviewRepository.findRankingWithCursorDesc(Period.DAILY, BASE_DATE, null,
                PageRequest.of(0, 10))).extracting(PopularReview::getReviewId)
                .containsExactly(second.getId());
        assertThat(queryService.getPopularBooks(Period.DAILY, BASE_DATE, null, "ASC", 10).content())
                .hasSize(1);

        em.createNativeQuery("delete from users").executeUpdate();
        assertThat(powerUserRepository.countByPeriodAndBaseDate(Period.DAILY, BASE_DATE)).isZero();

        aggregationService.aggregateAll(Period.DAILY, BASE_DATE.plusDays(1));

        assertThat(reviews(Period.DAILY)).isEmpty();
        assertThat(users(Period.DAILY)).isEmpty();
    }

    @Test
    @DisplayName("보관 기간 30일이 지난 순위는 지우고 30일까지는 남긴다")
    void deletesExpiredSnapshots() {
        review(book(), user("author"), 5, YESTERDAY);
        aggregate(Period.DAILY);

        aggregationService.aggregateAll(Period.DAILY, BASE_DATE.plusDays(30));
        assertThat(books(Period.DAILY)).hasSize(1);

        aggregationService.aggregateAll(Period.DAILY, BASE_DATE.plusDays(31));
        assertThat(books(Period.DAILY)).isEmpty();
    }

    @Test
    @DisplayName("순위는 1000위까지만 저장한다")
    void limitsRankCount() {
        em.createNativeQuery("""
                insert into users (id, email, nickname, password, created_at)
                select gen_random_uuid(), n || '@limit.com', 'user', repeat('a', 60), :at
                from generate_series(1, 1005) n""").setParameter("at", LONG_AGO).executeUpdate();
        Review review = review(book(), user("author"), 5, LONG_AGO);
        em.createNativeQuery("""
                insert into comments (id, review_id, user_id, content, created_at)
                select gen_random_uuid(), :review, id, '댓글', :at from users""")
                .setParameter("review", review.getId()).setParameter("at", YESTERDAY).executeUpdate();

        aggregate(Period.DAILY);

        assertThat(users(Period.DAILY)).hasSize(1000);
        // 가입 시각과 점수가 같으면 id 순서로 고정한다
        List<UUID> ids = users(Period.DAILY).stream().limit(900).map(PowerUser::getUserId).toList();
        assertThat(ids).isSorted();
    }

    @Test
    @DisplayName("인기 리뷰 10위까지만 알림 이벤트를 발행하고, 다시 집계할 때는 발행하지 않는다")
    void publishesTopTenOnce() {
        User author = user("author");
        User reader = user("reader");
        for (int i = 0; i < 11; i++) {
            like(review(book(), author, 5, YESTERDAY), reader, YESTERDAY);
        }

        aggregate(Period.DAILY);
        aggregate(Period.DAILY);

        assertThat(events.stream(PopularReviewRankedEvent.class))
                .extracting(PopularReviewRankedEvent::rank)
                .containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L);
    }

    private void aggregate(Period period) {
        em.flush();
        em.clear();
        aggregationService.aggregateAll(period, BASE_DATE);
        em.flush();
        em.clear();
    }

    private List<PopularBook> books(Period period) {
        return popularBookRepository.findAllByPeriodAndBaseDateOrderByRankAsc(period, BASE_DATE);
    }

    private List<PopularReview> reviews(Period period) {
        return popularReviewRepository.findAllByPeriodAndBaseDateOrderByRankAsc(period, BASE_DATE);
    }

    private List<PowerUser> users(Period period) {
        return powerUserRepository.findAllByPeriodAndBaseDateOrderByRankAsc(period, BASE_DATE);
    }

    private User user(String nickname) {
        return save(new User(UUID.randomUUID() + "@test.com", nickname, HASH));
    }

    private Book book() {
        return save(new Book("제목", "저자", "설명", "출판사", LocalDate.of(2026, 1, 1), null, null));
    }

    private Review review(Book book, User author, int rating, Instant createdAt) {
        return at("reviews", save(new Review(book, author, "내용", rating)), createdAt);
    }

    private void like(Review review, User user, Instant createdAt) {
        at("review_likes", save(new ReviewLike(review, user)), createdAt);
    }

    private Comment comment(Review review, User user, Instant createdAt) {
        return at("comments", save(new Comment(review, user, "댓글")), createdAt);
    }

    private <T> T save(T entity) {
        em.persist(entity);
        em.flush();
        return entity;
    }

    // 생성 시각은 엔티티로 바꿀 수 없어서 저장 후 테이블을 직접 바꾼다
    private <T extends BaseEntity> T at(String table, T entity, Instant createdAt) {
        em.createNativeQuery("update " + table + " set created_at = :at where id = :id")
                .setParameter("at", createdAt)
                .setParameter("id", entity.getId())
                .executeUpdate();
        return entity;
    }

    private void softDelete(String table, BaseEntity entity) {
        em.createNativeQuery("update " + table + " set deleted_at = :at where id = :id")
                .setParameter("at", END)
                .setParameter("id", entity.getId())
                .executeUpdate();
    }
}
