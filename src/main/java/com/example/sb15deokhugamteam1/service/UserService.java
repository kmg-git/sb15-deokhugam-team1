package com.example.sb15deokhugamteam1.service;

import com.example.sb15deokhugamteam1.dto.request.UserLoginRequest;
import com.example.sb15deokhugamteam1.dto.request.UserRegisterRequest;
import com.example.sb15deokhugamteam1.dto.request.UserUpdateRequest;
import com.example.sb15deokhugamteam1.dto.response.UserDto;
import com.example.sb15deokhugamteam1.entity.User;
import com.example.sb15deokhugamteam1.exception.user.DuplicateUserEmailException;
import com.example.sb15deokhugamteam1.exception.user.LoginFailedException;
import com.example.sb15deokhugamteam1.exception.user.UserForbiddenException;
import com.example.sb15deokhugamteam1.exception.user.UserNotFoundException;
import com.example.sb15deokhugamteam1.mapper.dto.UserMapper;
import com.example.sb15deokhugamteam1.repository.CommentRepository;
import com.example.sb15deokhugamteam1.repository.ReviewRepository;
import com.example.sb15deokhugamteam1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {
    private final UserRepository userRepository;
    private final ReviewRepository reviewRepository;
    private final CommentRepository commentRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public UserDto register(UserRegisterRequest userRegisterRequest) {
        // 이메일 중복 검사. 중복이면 DuplicateUserEmailException을 던진다.
        if (userRepository.existsByEmail(userRegisterRequest.email())) {
            throw new DuplicateUserEmailException(userRegisterRequest.email());
        }

        // 저장소에 저장 후 돌려받은 변수를 돌려줘야 id랑 createdAt이 생겨있음
        User user = userRepository.save(
                new User(
                    userRegisterRequest.email(),
                    userRegisterRequest.nickname(),
                    passwordEncoder.encode(userRegisterRequest.password())
                )
        );

        return UserMapper.toDto(user);
    }

    @Transactional(readOnly = true)
    public UserDto login(UserLoginRequest userLoginRequest) {
        // 이메일이 없어 user가 빈 경우. 로그인 실패
        User user = userRepository.findByEmailAndDeletedAtIsNull(userLoginRequest.email())
                .orElseThrow(LoginFailedException::new);

        if (!passwordEncoder.matches(userLoginRequest.password(), user.getPassword())) {
            throw new LoginFailedException();
        }

        return UserMapper.toDto(user);
    }

    @Transactional(readOnly = true)
    public UserDto find(UUID userId) {
        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        return UserMapper.toDto(user);
    }

    @Transactional
    public UserDto update(UUID userId, UUID requestUserId, UserUpdateRequest userUpdateRequest) {
        // 본인만 수정할 수 있다.
        if (!userId.equals(requestUserId)) {
            throw new UserForbiddenException(userId);
        }

        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        user.updateNickname(userUpdateRequest.nickname());

        return UserMapper.toDto(user);
    }

    @Transactional
    public void softDelete(UUID userId, UUID requestUserId) {
        // 본인만 삭제할 수 있다.
        if (!userId.equals(requestUserId)) {
            throw new UserForbiddenException(userId);
        }

        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        user.softDelete();
    }

    /** 얘가 수동으로 API를 통해 유저를 물리 삭제할 때 쓰는 방식. **/
    @Transactional
    public void hardDelete(UUID userId, UUID requestUserId) {
        // 본인만 삭제할 수 있다.
        if (!userId.equals(requestUserId)) {
            throw new UserForbiddenException(userId);
        }

        // 논리 삭제 여부와 상관없이 있는 유저인지 확인한다.
        if (!userRepository.existsById(userId)) {
            throw new UserNotFoundException(userId);
        }

        removeUsers(List.of(userId));
    }

    /** 논리 삭제 후 1일이 지난 유저를 물리 삭제한다. **/
    @Transactional
    public void hardDeleteExpired() {
        // 물리 삭제 대상 판별
        List<UUID> ids = userRepository.findIdsByDeletedAtBefore(Instant.now()
                .minus(1, ChronoUnit.DAYS));

        // 물리 삭제 대상 0명(빈 상태)일 때, 그냥 종료
        if (ids.isEmpty()) return;

        removeUsers(ids);
    }

    // 유저를 지우기 전에 통계를 맞추고, 마지막에 유저를 한 번에 지운다.
    private void removeUsers(List<UUID> ids) {
        ids.forEach(id -> {
            commentRepository.deleteByUserIdAndDecreaseReviewCommentCounts(id);
            reviewRepository.cleanupUserData(id);
        });
        userRepository.deleteAllByIdInBatch(ids);
    }
}
