
package com.example.sb15deokhugamteam1.service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.example.sb15deokhugamteam1.dto.request.ReviewCreateRequest;
import com.example.sb15deokhugamteam1.dto.request.ReviewSearchRequest;
import com.example.sb15deokhugamteam1.dto.request.ReviewUpdateRequest;
import com.example.sb15deokhugamteam1.dto.response.ReviewDto;
import com.example.sb15deokhugamteam1.dto.response.ReviewPageResponse;
import com.example.sb15deokhugamteam1.dto.response.ReviewLikeDto;
import com.example.sb15deokhugamteam1.entity.Book;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.ReviewLike;
import com.example.sb15deokhugamteam1.entity.User;
import com.example.sb15deokhugamteam1.event.ReviewLikedEvent;
import com.example.sb15deokhugamteam1.exception.book.BookNotFoundException;
import com.example.sb15deokhugamteam1.exception.user.UserNotFoundException;
import com.example.sb15deokhugamteam1.exception.review.InvalidReviewInputException;
import com.example.sb15deokhugamteam1.exception.review.InvalidReviewQueryException;
import com.example.sb15deokhugamteam1.exception.review.ReviewAlreadyExistsException;
import com.example.sb15deokhugamteam1.exception.review.ReviewForbiddenException;
import com.example.sb15deokhugamteam1.exception.review.ReviewNotFoundException;
import com.example.sb15deokhugamteam1.mapper.dto.ReviewMapper;
import com.example.sb15deokhugamteam1.repository.BookRepository;
import com.example.sb15deokhugamteam1.repository.ReviewCleanupRepository;
import com.example.sb15deokhugamteam1.repository.ReviewLikeRepository;
import com.example.sb15deokhugamteam1.repository.ReviewQueryRepository;
import com.example.sb15deokhugamteam1.repository.ReviewRepository;
import com.example.sb15deokhugamteam1.repository.UserRepository;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReviewService {

    private static final String ACTIVE_REVIEW_UNIQUE_CONSTRAINT =
            "uq_reviews_active_book_user";

    private final ReviewRepository reviewRepository;
    private final BookRepository bookRepository;
    private final UserRepository userRepository;
    private final ReviewQueryRepository reviewQueryRepository;
    private final ReviewLikeRepository reviewLikeRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final ReviewCleanupRepository reviewCleanupRepository;

    // 리뷰 등록
    @Transactional
    public ReviewDto create(UUID userId, ReviewCreateRequest request) {

        // 삭제되지 않은 사용자 조회
        User user = userRepository.findById(userId)
                .filter(foundUser -> foundUser.getDeletedAt() == null)
                .orElseThrow(() -> new UserNotFoundException(userId));

        // 삭제되지 않은 도서 조회
        Book book = bookRepository.findByIdAndDeletedAtIsNull(request.getBookId())
                .orElseThrow(() -> new BookNotFoundException(request.getBookId()));

        // 삭제되지 않은 리뷰만 중복 검사
        if (reviewRepository.existsByBook_IdAndUser_IdAndDeletedAtIsNull(
                book.getId(),
                user.getId()
        )) {
            throw new ReviewAlreadyExistsException(book.getId());
        }

        // 리뷰 생성
        Review review = new Review(
                book,
                user,
                request.getContent(),
                request.getRating()
        );

        // 리뷰 저장 및 DB 중복 제약 조건 예외 처리
        Review savedReview;

        try {
            savedReview = reviewRepository.saveAndFlush(review);
        } catch (DataIntegrityViolationException exception) {
            if (isActiveReviewUniqueViolation(exception)) {
                throw new ReviewAlreadyExistsException(book.getId());
            }

            throw exception;
        }

        // 도서 리뷰 통계 증가
        int updatedCount = bookRepository.increaseReview(
                book.getId(),
                request.getRating()
        );

        if (updatedCount != 1) {
            throw new IllegalStateException(
                    "도서 리뷰 통계 갱신에 실패했습니다."
            );
        }

        return ReviewMapper.toDto(savedReview);
    }

    // 활성 리뷰 중복 제약 조건 위반 여부 확인
    private boolean isActiveReviewUniqueViolation(Throwable exception) {
        Throwable cause = exception;

        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return ACTIVE_REVIEW_UNIQUE_CONSTRAINT.equals(
                        violation.getConstraintName()
                );
            }

            cause = cause.getCause();
        }

        return false;
    }

    // 리뷰 수정
    @Transactional
    public ReviewDto update(
            UUID reviewId,
            UUID userId,
            ReviewUpdateRequest request
    ) {

        Review review = reviewRepository.findByIdAndDeletedAtIsNull(reviewId)
                .orElseThrow(() -> new ReviewNotFoundException(reviewId));

        if (request.getContent() == null && request.getRating() == null) {
            throw new InvalidReviewInputException(
                    "수정할 내용이나 별점을 하나 이상 입력해야 합니다."
            );
        }

        User user = review.getUser();

        if (user.getDeletedAt() != null
                || !user.getId().equals(userId)) {
            throw new ReviewForbiddenException(reviewId);
        }

        int oldRating = review.getRating();

        review.update(
                request.getContent(),
                request.getRating()
        );

        // 별점 변경 시에만 통계 갱신
        if (request.getRating() != null
                && oldRating != request.getRating()) {

            int diff = request.getRating() - oldRating;

            int updatedCount = bookRepository.changeReviewRating(
                    review.getBook().getId(),
                    diff
            );

            if (updatedCount != 1) {
                throw new IllegalStateException(
                        "도서 별점 통계 갱신에 실패했습니다."
                );
            }
        }

        boolean likedByMe = reviewLikeRepository
                .findByReview_IdAndUser_Id(reviewId, userId)
                .isPresent();

        return ReviewMapper.toDto(review, likedByMe);
    }

    // 리뷰 논리 삭제
    @Transactional
    public void delete(UUID reviewId, UUID userId) {

        // 삭제되지 않은 리뷰만 조회
        Review review = reviewRepository.findByIdAndDeletedAtIsNull(reviewId)
                .orElseThrow(() -> new ReviewNotFoundException(reviewId));

        User user = review.getUser();

        if (user.getDeletedAt() != null
                || !user.getId().equals(userId)) {
            throw new ReviewForbiddenException(reviewId);
        }

        int oldRating = review.getRating();
        UUID bookId = review.getBook().getId();

        // 논리 삭제
        review.softDelete();

        // 도서 통계 감소
        int updatedCount = bookRepository.decreaseReview(
                bookId,
                oldRating
        );

        if (updatedCount != 1) {
            throw new IllegalStateException(
                    "도서 리뷰 통계 갱신에 실패했습니다."
            );
        }
    }

    // 리뷰 물리 삭제
    @Transactional
    public void hardDelete(UUID reviewId, UUID userId) {

        // 논리 삭제 여부와 관계없이 조회
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new ReviewNotFoundException(reviewId));

        // 작성자 확인
        if (!review.getUser().getId().equals(userId)) {
            throw new ReviewForbiddenException(reviewId);
        }

        // 아직 논리 삭제되지 않은 리뷰만 통계 감소
        if (!review.isDeleted()) {

            int updatedCount = bookRepository.decreaseReview(
                    review.getBook().getId(),
                    review.getRating()
            );

            if (updatedCount != 1) {
                throw new IllegalStateException(
                        "도서 리뷰 통계 갱신에 실패했습니다."
                );
            }
        }

        // 외래 키 제약 조건을 고려해 연관 데이터부터 삭제
        reviewCleanupRepository.deleteNotificationsByReviewId(reviewId);
        reviewCleanupRepository.deleteCommentsByReviewId(reviewId);
        reviewLikeRepository.deleteAllByReviewId(reviewId);

        // 마지막으로 리뷰 물리 삭제
        reviewRepository.delete(review);
    }

    // 리뷰 단건 조회
    @Transactional(readOnly = true)
    public ReviewDto get(UUID reviewId, UUID userId) {

        Review review = reviewRepository.findByIdAndDeletedAtIsNull(reviewId)
                .orElseThrow(() -> new ReviewNotFoundException(reviewId));

        boolean likedByMe = reviewLikeRepository
                .findByReview_IdAndUser_Id(reviewId, userId)
                .isPresent();

        return ReviewMapper.toDto(review, likedByMe);
    }

    // 도서별 리뷰 조회
    @Transactional(readOnly = true)
    public Page<ReviewDto> getAllByBook(
            UUID bookId,
            Pageable pageable
    ) {

        Page<Review> reviews =
                reviewRepository.findAllByBook_IdAndDeletedAtIsNull(
                        bookId,
                        pageable
                );

        return reviews.map(ReviewMapper::toDto);
    }

    // 리뷰 검색
    @Transactional(readOnly = true)
    public ReviewPageResponse search(ReviewSearchRequest request) {
        return search(request, null);
    }

    // 요청자의 좋아요 여부를 포함한 리뷰 검색
    @Transactional(readOnly = true)
    public ReviewPageResponse search(
            ReviewSearchRequest request,
            UUID requestUserId
    ) {

        int limit = request.getLimit() == null ? 50 : request.getLimit();

        if (limit <= 0) {
            throw new InvalidReviewQueryException(
                    "조회 개수는 1 이상이어야 합니다."
            );
        }

        String orderBy = request.getOrderBy();

        if (orderBy == null || orderBy.isBlank()) {
            orderBy = "createdAt";
        }

        if (!orderBy.equals("createdAt") && !orderBy.equals("rating")) {
            throw new InvalidReviewQueryException(
                    "지원하지 않는 정렬 기준입니다."
            );
        }

        String direction = request.getDirection();

        if (direction == null || direction.isBlank()) {
            direction = "DESC";
        }

        direction = direction.toUpperCase(Locale.ROOT);

        if (!direction.equals("ASC") && !direction.equals("DESC")) {
            throw new InvalidReviewQueryException(
                    "지원하지 않는 정렬 방향입니다."
            );
        }

        List<Review> reviews = reviewQueryRepository.searchReviews(
                request.getUserId(),
                request.getBookId(),
                request.getKeyword(),
                orderBy,
                direction,
                request.getCursor(),
                request.getAfter(),
                limit
        );

        boolean hasNext = reviews.size() > limit;

        if (hasNext) {
            reviews.remove(reviews.size() - 1);
        }

        String nextCursor = null;
        Instant nextAfter = null;

        if (hasNext && !reviews.isEmpty()) {
            Review lastReview = reviews.get(reviews.size() - 1);

            if (orderBy.equals("rating")) {
                nextCursor = lastReview.getRating()
                        + "|" + lastReview.getCreatedAt()
                        + "|" + lastReview.getId();
            } else {
                nextCursor = lastReview.getCreatedAt()
                        + "|" + lastReview.getId();
            }

            nextAfter = lastReview.getCreatedAt();
        }

        Set<UUID> reviewIds = reviews.stream()
                .map(Review::getId)
                .collect(Collectors.toSet());

        Set<UUID> likedReviewIds;

        if (requestUserId != null && !reviewIds.isEmpty()) {
            likedReviewIds = reviewLikeRepository
                    .findAllByUser_IdAndReview_IdIn(requestUserId, reviewIds)
                    .stream()
                    .map(reviewLike -> reviewLike.getReview().getId())
                    .collect(Collectors.toSet());
        } else {
            likedReviewIds = Set.of();
        }

        List<ReviewDto> content = reviews.stream()
                .map(review -> ReviewMapper.toDto(
                        review,
                        likedReviewIds.contains(review.getId())
                ))
                .toList();

        long totalElements = reviewQueryRepository.countReviews(
                request.getUserId(),
                request.getBookId(),
                request.getKeyword()
        );

        return new ReviewPageResponse(
                content,
                nextCursor,
                nextAfter,
                content.size(),
                totalElements,
                hasNext
        );
    }

    // 좋아요 등록 및 취소
    @Transactional
    public ReviewLikeDto toggleLike(UUID reviewId, UUID userId) {

        // 동시성 제어를 위해 비관적 락으로 리뷰 조회
        Review review = reviewRepository
                .findByIdAndDeletedAtIsNullForUpdate(reviewId)
                .orElseThrow(() -> new ReviewNotFoundException(reviewId));

        // 삭제되지 않은 사용자 조회
        User user = userRepository.findById(userId)
                .filter(foundUser -> foundUser.getDeletedAt() == null)
                .orElseThrow(() -> new UserNotFoundException(userId));

        // 기존 좋아요 조회
        var existingLike = reviewLikeRepository
                .findByReview_IdAndUser_Id(reviewId, userId);

        boolean liked;

        if (existingLike.isPresent()) {

            // 기존 좋아요 취소
            reviewLikeRepository.delete(existingLike.get());

            // DB에서 리뷰 좋아요 수 직접 감소
            int updatedCount = reviewRepository.decreaseLikeCount(reviewId);

            if (updatedCount != 1) {
                throw new ReviewNotFoundException(reviewId);
            }

            liked = false;

        } else {

            // 새 좋아요 등록
            ReviewLike reviewLike = new ReviewLike(review, user);
            reviewLikeRepository.save(reviewLike);

            // DB에서 리뷰 좋아요 수 직접 증가
            int updatedCount = reviewRepository.increaseLikeCount(reviewId);

            if (updatedCount != 1) {
                throw new ReviewNotFoundException(reviewId);
            }

            // 리뷰 좋아요 이벤트 발행
            eventPublisher.publishEvent(
                    new ReviewLikedEvent(
                            review.getId(),
                            review.getUser().getId(),
                            user.getId(),
                            user.getNickname()
                    )
            );

            liked = true;
        }

        return new ReviewLikeDto(reviewId, userId, liked);
    }

    // 사용자 물리 삭제 시 리뷰 도메인 데이터 정리
    @Transactional
    public void cleanupByUserId(UUID userId) {

       // 사용자가 작성한 리뷰 정보 조회
       // BookRepository의 통계 갱신 쿼리가 영속성 컨텍스트를 초기화 하므로
        // 필요한 값들을 먼저 추출한다
        List<ReviewCleanupTarget> authoredReviews =
                reviewRepository.findAllByUser_Id(userId)
                        .stream()
                        .map(review -> new ReviewCleanupTarget(
                                review.getId(),
                                review.getBook().getId(),
                                review.getRating(),
                                review.isDeleted()
                        ))
                        .toList();

        Set<UUID> authoredReviewIds = authoredReviews.stream()
                .map(ReviewCleanupTarget::reviewId)
                .collect(Collectors.toSet());

        // 사용자가 다른 리뷰에 남긴 좋아요 대상 조회
        List<UUID> likedReviewIds = reviewLikeRepository
                .findAllByUser_Id(userId)
                .stream()
                .map(reviewLike -> reviewLike.getReview().getId())
                .distinct()
                .toList();

        // 작성한 리뷰 중 활성 리뷰만 도서 통계 감소
        for (ReviewCleanupTarget target : authoredReviews) {
            if (target.deleted()) {
                continue;
            }

            int updatedCount = bookRepository.decreaseReview(
                    target.bookId(),
                    target.rating()
            );

            if (updatedCount != 1) {
                throw new IllegalStateException(
                        "사용자 리뷰 삭제 중 도서 통계 갱신에 실패했습니다."
                );
            }
        }

        // 다른 사용자의 활성 리뷰에 남긴 좋아요 수 감소
        // 본인이 작성한 리뷰는 어차피 삭제하므로 좋아요 수를 별도로 감소시키지 않는다.
        for (UUID reviewId : likedReviewIds) {
            if (authoredReviewIds.contains(reviewId)) {
                continue;
            }

            // 논리 삭제된 리뷰는 decreaseLikeCount 쿼리의 조건에 걸리지 않아
            // 0건이 반환될 수 있으므로 결과를 강제 검사하지 않는다.
            reviewRepository.decreaseLikeCount(reviewId);
        }

        // 작성한 리뷰에 연결된 알림, 댓글, 좋아요 삭제
        for (ReviewCleanupTarget target : authoredReviews) {
            reviewCleanupRepository.deleteNotificationsByReviewId(
                    target.reviewId()
            );

            reviewCleanupRepository.deleteCommentsByReviewId(
                    target.reviewId()
            );

            reviewLikeRepository.deleteAllByReviewId(
                    target.reviewId()
            );
        }

        // 사용자가 다른 리뷰에 남긴 좋아요 삭제
        reviewLikeRepository.deleteAllByUserId(userId);

        // 사용자가 작성한 리뷰 물리 삭제
        reviewRepository.deleteAllByUserId(userId);
    }

    // 사용자 리뷰 정리에 필요한 정보
    private record ReviewCleanupTarget(
            UUID reviewId,
            UUID bookId,
            int rating,
            boolean deleted
    ) {
    }
}
