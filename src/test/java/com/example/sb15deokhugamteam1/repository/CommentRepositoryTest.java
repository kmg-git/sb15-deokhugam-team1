package com.example.sb15deokhugamteam1.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.sb15deokhugamteam1.config.JpaConfig;
import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.entity.Book;
import com.example.sb15deokhugamteam1.entity.Comment;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@DataJpaTest(properties = "spring.test.database.replace=NONE")
@Import({JpaConfig.class, PostgresTestConfig.class})
class CommentRepositoryTest {

    // schema.sql이 password를 60자 이상으로 검사한다.
    private static final String HASH = "$2a$10$" + "a".repeat(53);

    private static final Instant EARLIER = Instant.parse("2026-11-26T01:00:00Z");
    private static final Instant CURSOR_TIME = EARLIER.plusSeconds(60);
    private static final Instant LATER = CURSOR_TIME.plusSeconds(60);
    private static final UUID MISSING_ID = new UUID(0, 0);

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private EntityManager entityManager;

    private User author;
    private Review review;
    private Review otherReview;

    @BeforeEach
    void setUp() {
        author = new User("comment@test.com", "commenter", HASH);
        User otherAuthor = new User("other@test.com", "other", HASH);
        Book book = new Book("Title", "Author", "Description", "Publisher",
                LocalDate.of(2026, 1, 1), null, null);
        entityManager.persist(author);
        entityManager.persist(otherAuthor);
        entityManager.persist(book);
        review = new Review(book, author, "First review", 5);
        otherReview = new Review(book, otherAuthor, "Second review", 4);
        entityManager.persist(review);
        entityManager.persist(otherReview);
    }

    @Test
    void 회원_댓글을_일괄_삭제하고_리뷰_ID와_활성_여부를_반환한다() {
        // given
        User otherAuthor = otherReview.getUser();
        Comment active = commentRepository.save(new Comment(otherReview, author, "Active"));
        Comment anotherActive = commentRepository.save(new Comment(otherReview, author, "Another active"));
        Comment deleted = new Comment(otherReview, author, "Already deleted");
        deleted.softDelete();
        commentRepository.save(deleted);
        Comment retained = commentRepository.save(new Comment(otherReview, otherAuthor, "Retained"));
        for (int i = 0; i < 3; i++) {
            reviewRepository.increaseCommentCount(otherReview.getId());
        }
        flushAndClear();

        // when
        var deletedComments = commentRepository.deleteByUserIdReturningComments(author.getId());
        reviewRepository.decreaseCommentCountBy(otherReview.getId(), 2);
        flushAndClear();

        // then
        assertThat(deletedComments).extracting(CommentRepository.DeletedComment::getReviewId)
                .containsExactly(otherReview.getId(), otherReview.getId(), otherReview.getId());
        assertThat(deletedComments).extracting(CommentRepository.DeletedComment::getActive)
                .containsExactlyInAnyOrder(true, true, false);
        assertThat(commentRepository.findAllById(List.of(
                active.getId(), anotherActive.getId(), deleted.getId(), retained.getId())))
                .extracting(Comment::getId)
                .containsExactly(retained.getId());
        assertThat(reviewRepository.findById(otherReview.getId()).orElseThrow().getCommentCount())
                .isEqualTo(1);
    }

    @Test
    void 댓글을_저장하고_ID로_조회한다() {
        // given
        Comment comment = new Comment(review, author, "Saved comment");

        // when
        Comment saved = commentRepository.save(comment);
        flushAndClear();
        Comment found = commentRepository.findById(saved.getId()).orElseThrow();
        var missing = commentRepository.findById(MISSING_ID);

        // then
        assertThat(saved.getId()).isNotNull();
        assertThat(found.getContent()).isEqualTo("Saved comment");
        assertThat(found.getReview().getId()).isEqualTo(review.getId());
        assertThat(found.getUser().getId()).isEqualTo(author.getId());
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getDeletedAt()).isNull();
        assertThat(missing).isEmpty();
    }

    @Test
    void 삭제되지_않은_댓글만_ID로_조회한다() {
        // given
        Comment active = commentRepository.save(new Comment(review, author, "Active"));
        Comment deleted = saveDeletedComment();
        flushAndClear();

        // when
        var foundActive = commentRepository.findByIdAndDeletedAtIsNull(active.getId());
        var foundDeleted = commentRepository.findByIdAndDeletedAtIsNull(deleted.getId());
        var missing = commentRepository.findByIdAndDeletedAtIsNull(MISSING_ID);
        var deletedById = commentRepository.findById(deleted.getId());

        // then
        assertThat(foundActive).map(Comment::getId).contains(active.getId());
        assertThat(foundDeleted).isEmpty();
        assertThat(missing).isEmpty();
        assertThat(deletedById).map(Comment::isDeleted).contains(true);
    }

    @Test
    void 지정한_리뷰에서_삭제되지_않은_댓글만_센다() {
        // given
        commentRepository.save(new Comment(review, author, "First"));
        commentRepository.save(new Comment(review, author, "Second"));
        saveDeletedComment();
        commentRepository.save(new Comment(otherReview, author, "Other review"));
        flushAndClear();

        // when
        long count = commentRepository.countByReview_IdAndDeletedAtIsNull(review.getId());
        long missingReviewCount = commentRepository.countByReview_IdAndDeletedAtIsNull(MISSING_ID);

        // then
        assertThat(count).isEqualTo(2);
        assertThat(missingReviewCount).isZero();
    }

    @ParameterizedTest
    @EnumSource(Sort.Direction.class)
    void 생성_시각과_ID를_기준으로_댓글을_페이지_조회한다(Sort.Direction direction) {
        // given
        saveCommentAt(EARLIER);
        saveCommentAt(CURSOR_TIME);
        saveCommentAt(CURSOR_TIME);
        saveCommentAt(LATER);
        saveDeletedComment();
        commentRepository.save(new Comment(otherReview, author, "Other review"));
        flushAndClear();

        Sort sort = Sort.by(direction, "createdAt", "id");
        boolean ascending = direction.isAscending();

        // when
        List<Comment> firstPage = commentRepository.findActiveByReviewIdWithCursor(
                review.getId(), true, ascending, null, null, PageRequest.of(0, 2, sort));

        // then
        assertThat(firstPage).extracting(Comment::getCreatedAt)
                .containsExactly(ascending ? EARLIER : LATER, CURSOR_TIME);
        Comment cursor = firstPage.get(1);
        assertThat(entityManager.getEntityManagerFactory().getPersistenceUnitUtil()
                .isLoaded(cursor, "user")).isTrue();

        // when
        List<Comment> nextPage = commentRepository.findActiveByReviewIdWithCursor(
                review.getId(), false, ascending, cursor.getCreatedAt(), cursor.getId(),
                PageRequest.of(0, 10, sort));

        // then
        assertThat(nextPage).extracting(Comment::getCreatedAt)
                .containsExactly(CURSOR_TIME, ascending ? LATER : EARLIER);
        assertThat(nextPage).extracting(Comment::getId)
                .doesNotContain(firstPage.get(0).getId(), cursor.getId());
    }

    @Test
    void 삭제되지_않은_댓글에만_쓰기_잠금을_건다() {
        // given
        Comment active = commentRepository.save(new Comment(review, author, "Active"));
        Comment deleted = saveDeletedComment();
        flushAndClear();

        // when
        Comment locked = commentRepository.findActiveByIdForUpdate(active.getId()).orElseThrow();
        var foundDeleted = commentRepository.findActiveByIdForUpdate(deleted.getId());
        var missing = commentRepository.findActiveByIdForUpdate(MISSING_ID);

        // then
        assertThat(locked.getId()).isEqualTo(active.getId());
        assertThat(entityManager.getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        assertThat(foundDeleted).isEmpty();
        assertThat(missing).isEmpty();
    }

    @Test
    void 삭제된_댓글에도_쓰기_잠금을_걸_수_있다() {
        // given
        Comment deleted = saveDeletedComment();
        flushAndClear();

        // when
        Comment locked = commentRepository.findByIdForUpdate(deleted.getId()).orElseThrow();
        var missing = commentRepository.findByIdForUpdate(MISSING_ID);

        // then
        assertThat(locked.getId()).isEqualTo(deleted.getId());
        assertThat(locked.isDeleted()).isTrue();
        assertThat(entityManager.getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        assertThat(missing).isEmpty();
    }

    private Comment saveDeletedComment() {
        Comment comment = new Comment(review, author, "Deleted");
        comment.softDelete();
        return commentRepository.save(comment);
    }

    private void saveCommentAt(Instant createdAt) {
        Comment comment = commentRepository.saveAndFlush(new Comment(review, author, "Comment"));
        entityManager.createNativeQuery("update comments set created_at = :createdAt where id = :id")
                .setParameter("createdAt", createdAt)
                .setParameter("id", comment.getId())
                .executeUpdate();
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
