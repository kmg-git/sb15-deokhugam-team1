package com.example.sb15deokhugamteam1.config;


import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 스케줄링을 켜서, @Scheduled가 붙은 메서드가 정해진 시각에 실제로 실행되게 한다.
 * 이 설정이 없으면 @Scheduled는 아무 동작도 하지 않는다. (현재는 알림 정리 스케줄러가 사용)
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}