package com.example.sb15deokhugamteam1.repository;

import com.example.sb15deokhugamteam1.entity.Comment;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CommentRepository extends JpaRepository<Comment, UUID> {
    Optional<Comment> findByIdAndDeletedAtIsNull(UUID id);

    @Query("""
            select c from Comment c
            join fetch c.user
            where c.review.id = :reviewId and c.deletedAt is null
              and (
                :firstPage = true
                or (:ascending = true and (
                  c.createdAt > :after or (c.createdAt = :after and c.id > :cursorId)
                ))
                or (:ascending = false and (
                  c.createdAt < :after or (c.createdAt = :after and c.id < :cursorId)
                ))
              )
            """)
    List<Comment> findActiveByReviewIdWithCursor(
            @Param("reviewId") UUID reviewId,
            @Param("firstPage") boolean firstPage,
            @Param("ascending") boolean ascending,
            @Param("after") Instant after,
            @Param("cursorId") UUID cursorId,
            Pageable pageable
    );

    long countByReview_IdAndDeletedAtIsNull(UUID reviewId);

    @Query(value = """
            WITH deleted_comments AS (
                DELETE FROM comments
                WHERE user_id = :userId
                RETURNING review_id, deleted_at
            )
            SELECT review_id AS "reviewId", deleted_at IS NULL AS active
            FROM deleted_comments
            """, nativeQuery = true)
    List<DeletedComment> deleteByUserIdReturningComments(@Param("userId") UUID userId);

    interface DeletedComment {
        UUID getReviewId();
        boolean getActive();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Comment c where c.id = :id and c.deletedAt is null")
    Optional<Comment> findActiveByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Comment c where c.id = :id")
    Optional<Comment> findByIdForUpdate(@Param("id") UUID id);
}
