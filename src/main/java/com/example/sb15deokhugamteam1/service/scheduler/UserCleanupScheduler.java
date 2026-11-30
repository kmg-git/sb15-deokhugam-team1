package com.example.sb15deokhugamteam1.service.scheduler;

import com.example.sb15deokhugamteam1.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 논리 삭제 후 1일이 지난 유저를 1 시간마다 물리 삭제한다.
@Component
@RequiredArgsConstructor
public class UserCleanupScheduler {

    private final UserService userService;

    @Scheduled(cron = "0 0 * * * *")
    public void deleteExpiredUsers() {
        userService.hardDeleteExpired();
    }
}