package com.example.sb15deokhugamteam1.mapper.dto;

import com.example.sb15deokhugamteam1.dto.response.NotificationDto;
import com.example.sb15deokhugamteam1.entity.Notification;
import com.example.sb15deokhugamteam1.entity.Review;

/** 알림 엔티티를 응답 DTO로 바꾸는 매퍼. 상태가 없어서 static 메서드로만 쓴다 */
public class NotificationMapper {

    private NotificationMapper() {
    }

    /** 알림 + 연결된 리뷰의 id·내용을 합쳐 NotificationDto로 만든다 */
    public static NotificationDto toDto(Notification notification) {
        Review review = notification.getReview();
        return new NotificationDto(
                notification.getId(),
                notification.getUser().getId(),
                review.getId(),
                review.getContent(),
                notification.getMessage(),
                notification.getConfirmed(),
                notification.getCreatedAt(),
                notification.getUpdatedAt()
        );
    }
}
