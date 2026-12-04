package com.example.sb15deokhugamteam1.service;

import com.example.sb15deokhugamteam1.dto.page.CursorPageResponseCommentDto;
import com.example.sb15deokhugamteam1.dto.request.CommentCreateRequest;
import com.example.sb15deokhugamteam1.dto.request.CommentUpdateRequest;
import com.example.sb15deokhugamteam1.dto.response.CommentDto;
import com.example.sb15deokhugamteam1.entity.Comment;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.User;
import com.example.sb15deokhugamteam1.event.CommentCreatedEvent;
import com.example.sb15deokhugamteam1.exception.comment.CommentNotEqualUserException;
import com.example.sb15deokhugamteam1.exception.comment.CommentNotFoundException;
import com.example.sb15deokhugamteam1.exception.comment.InvalidCursorException;
import com.example.sb15deokhugamteam1.exception.comment.InvalidPageSizeException;
import com.example.sb15deokhugamteam1.exception.review.ReviewNotFoundException;
import com.example.sb15deokhugamteam1.exception.user.UserNotFoundException;
import com.example.sb15deokhugamteam1.mapper.dto.CommentMapper;
import com.example.sb15deokhugamteam1.repository.CommentRepository;
import com.example.sb15deokhugamteam1.repository.ReviewRepository;
import com.example.sb15deokhugamteam1.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class CommentService {
    private final CommentRepository commentRepository;
    private final ReviewRepository reviewRepository;
    private final UserRepository userRepository;
    private final CommentMapper commentMapper;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public CommentDto create(CommentCreateRequest request) {
        Review review = reviewRepository.findActiveByIdForUpdate(request.reviewId())
                .orElseThrow(() -> new ReviewNotFoundException(request.reviewId()));
        User author = userRepository.findByIdAndDeletedAtIsNull(request.userId())
                .orElseThrow(() -> new UserNotFoundException(request.userId()));

        Comment comment = commentRepository.saveAndFlush(new Comment(review, author, request.content()));
        int updatedReviewRows = reviewRepository.increaseCommentCount(request.reviewId());
        if (updatedReviewRows == 0) {
            throw new ReviewNotFoundException(request.reviewId());
        }
        eventPublisher.publishEvent(new CommentCreatedEvent(
                review.getId(), review.getUser().getId(), author.getId(), author.getNickname()));
        CommentDto response = commentMapper.toDto(comment);
        log.info("댓글 생성 완료 commentId={}, reviewId={}, userId={}",
                comment.getId(), request.reviewId(), request.userId());
        return response;
    }

    @Transactional(readOnly = true)
    public CommentDto find(UUID commentId) {
        Comment comment = commentRepository.findByIdAndDeletedAtIsNull(commentId)
                .orElseThrow(() -> new CommentNotFoundException(commentId));
        CommentDto response = commentMapper.toDto(comment);
        log.debug("댓글 단건 조회 완료 commentId={}", commentId);
        return response;
    }

    @Transactional(readOnly = true)
    public CursorPageResponseCommentDto findByReviewId(
            UUID reviewId, Sort.Direction direction, String cursor, Instant after, int limit
    ) {
        // 1. 페이지 크기와 커서 입력을 검증하고, 조회 가능한 리뷰인지 확인한다.
        if (limit <= 0 || limit == Integer.MAX_VALUE) {
            throw new InvalidPageSizeException(limit);
        }
        UUID cursorId = parsePageCursor(cursor, after);
        if (!reviewRepository.existsByIdAndDeletedAtIsNull(reviewId)) {
            throw new ReviewNotFoundException(reviewId);
        }

        // 2. JPQL의 커서 조건으로 시작점을 정하고, 생성 시각과 ID 순으로 최대 limit + 1건을 조회한다.
        PageRequest page = PageRequest.of(0, limit + 1, Sort.by(direction, "createdAt", "id"));
        List<Comment> comments = commentRepository.findActiveByReviewIdWithCursor(
                reviewId, cursorId == null, direction.isAscending(), after, cursorId, page
        );
        // 3. 추가로 조회한 행은 다음 페이지가 있는지 판단하는 데 쓰고, 실제 응답의 마지막 행을 커서로 사용한다.
        boolean hasNext = comments.size() > limit;
        List<Comment> pageComments = hasNext ? comments.subList(0, limit) : comments;
        Comment last = hasNext ? pageComments.get(pageComments.size() - 1) : null;

        // 4. 댓글을 DTO로 변환하고, 커서 위치와 관계없이 해당 리뷰의 삭제되지 않은 댓글 전체 수를 담는다.
        CursorPageResponseCommentDto response = new CursorPageResponseCommentDto(
                pageComments.stream().map(commentMapper::toDto).toList(),
                last == null ? null : last.getId().toString(),
                last == null ? null : last.getCreatedAt(),
                pageComments.size(),
                commentRepository.countByReview_IdAndDeletedAtIsNull(reviewId),
                hasNext
        );
        log.debug("리뷰 댓글 목록 조회 완료 reviewId={}, resultCount={}, hasNext={}",
                reviewId, pageComments.size(), hasNext);
        return response;
    }

    private UUID parsePageCursor(String cursor, Instant after) {
        // 1. 댓글 ID와 생성 시각이 모두 없으면 첫 페이지로 처리한다.
        if (cursor == null && after == null) {
            return null;
        } else if (cursor == null || after == null) {
            // 2. 다음 페이지의 경계를 지정하려면 댓글 ID와 생성 시각이 모두 필요하다.
            throw new InvalidCursorException("cursor와 after를 함께 전달해야 합니다.");
        }
        // 3. 댓글 ID를 UUID로 변환하고, 표준 UUID 문자열 형식인지 확인한다.
        try {
            UUID id = UUID.fromString(cursor);
            if (id.toString().equalsIgnoreCase(cursor)) {
                return id;
            }
        } catch (IllegalArgumentException e) {
            throw new InvalidCursorException("cursor는 표준 UUID 형식이어야 합니다.", e);
        }
        throw new InvalidCursorException("cursor는 표준 UUID 형식이어야 합니다.");
    }

    @Transactional
    public CommentDto update(UUID commentId, UUID requesterId, CommentUpdateRequest request) {
        Comment comment = findActiveCommentForUpdate(commentId);
        verifyAuthor(comment, requesterId);
        comment.updateContent(request.content());
        commentRepository.flush();
        CommentDto response = commentMapper.toDto(comment);
        log.info("댓글 수정 완료 commentId={}, requesterId={}", commentId, requesterId);
        return response;
    }

    @Transactional
    public void softDelete(UUID commentId, UUID requesterId) {
        Comment comment = findActiveCommentForUpdate(commentId);
        verifyAuthor(comment, requesterId);
        comment.softDelete();
        decreaseCommentCount(comment.getReview().getId());
        log.info("댓글 논리 삭제 완료 commentId={}, requesterId={}", commentId, requesterId);
    }

    @Transactional
    public void hardDelete(UUID commentId, UUID requesterId) {
        Comment comment = commentRepository.findByIdForUpdate(commentId)
                .orElseThrow(() -> new CommentNotFoundException(commentId));
        verifyAuthor(comment, requesterId);
        if (!comment.isDeleted()) {
            decreaseCommentCount(comment.getReview().getId());
        }
        commentRepository.delete(comment);
        log.info("댓글 물리 삭제 완료 commentId={}, requesterId={}", commentId, requesterId);
    }

    /**
     * 트랜잭션 안에서 호출해야 함, FOR UPDATE 락 거는 것 추천
     * 유저를 삭제하기 전에 호출
     * 유저의 댓글을 모두 물리삭제하고, deletedAt이 null인 수만큼 리뷰의 commentCount 감소
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void hardDeleteByUserId(UUID userId) {
        Map<UUID, Integer> countsByReviewId = commentRepository.deleteByUserIdReturningComments(userId)
                .stream()
                .filter(CommentRepository.DeletedComment::getActive)
                .collect(Collectors.groupingBy(
                        CommentRepository.DeletedComment::getReviewId,
                        Collectors.summingInt(comment -> 1)));

        countsByReviewId.forEach(reviewRepository::decreaseCommentCountBy);
    }

    private Comment findActiveCommentForUpdate(UUID commentId) {
        return commentRepository.findActiveByIdForUpdate(commentId)
                .orElseThrow(() -> new CommentNotFoundException(commentId));
    }

    private void verifyAuthor(Comment comment, UUID requesterId) {
        if (!requesterId.equals(comment.getUser().getId())) {
            throw new CommentNotEqualUserException(requesterId);
        }
    }

    private void decreaseCommentCount(UUID reviewId) {
        int updatedReviewRows = reviewRepository.decreaseCommentCount(reviewId);
        if (updatedReviewRows == 0) {
            //변경 후 댓글 수를 비교하는게 아니라 변경된 레코드 수를 비교하는 것임
            throw new ReviewNotFoundException(reviewId);
        }
    }
}
