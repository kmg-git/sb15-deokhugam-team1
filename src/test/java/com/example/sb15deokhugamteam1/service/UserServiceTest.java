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
import com.example.sb15deokhugamteam1.repository.CommentRepository;
import com.example.sb15deokhugamteam1.repository.ReviewRepository;
import com.example.sb15deokhugamteam1.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
public class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private ReviewRepository reviewRepository;

    @Mock
    private CommentRepository commentRepository;

    @InjectMocks
    private UserService userService;

    @Test
    @DisplayName(value = "이미 있는 이메일")
    void verify_email() {
        UserRegisterRequest userRegisterRequest = new UserRegisterRequest("test@test.com", "seok0630", "test1234!");

        given(userRepository.existsByEmail("test@test.com")).willReturn(true); // test@test.com 이 들어오면 이미 존재한다는 값을 주는거고

        assertThatThrownBy(() -> userService.register(userRegisterRequest)).isInstanceOf(DuplicateUserEmailException.class);
    }

    @Test
    @DisplayName(value = "정상 가입이면 UserDTO 돌려주기")
    void register_success() {
        UserRegisterRequest userRegisterRequest = new UserRegisterRequest("test@test.com", "seok0630", "test1234!");
        given(userRepository.existsByEmail("test@test.com")).willReturn(false);
        given(userRepository.save(any(User.class))).willAnswer(invocation -> invocation.getArgument(0));

        UserDto userDto = userService.register(userRegisterRequest);

        assertThat(userDto.email()).isEqualTo("test@test.com");
        assertThat(userDto.nickname()).isEqualTo("seok0630");
    }

    @Test
    @DisplayName(value = "비밀번호 암호화 검증")
    void encode_password() {
        UserRegisterRequest userRegisterRequest = new UserRegisterRequest("test@test.com", "seok0630", "test1234!");
        given(userRepository.existsByEmail("test@test.com")).willReturn(false);
        given(userRepository.save(any(User.class))).willAnswer(invocation -> invocation.getArgument(0));

        userService.register(userRegisterRequest);

        // passwordEncoder를 불러 인코딩된 raw 암호가 test1234! 였는지 검증
        verify(passwordEncoder).encode("test1234!");
    }


    /** Login 테스트 **/

    @Test
    @DisplayName(value = "정상 로그인이면 UserDTO 돌려주기")
    void login_success() {
        UserLoginRequest userLoginRequest = new UserLoginRequest("test@test.com", "test1234!");

        User user = new User(userLoginRequest.email(), "seok0630", "hashed");
        given(userRepository.findByEmailAndDeletedAtIsNull(userLoginRequest.email())).willReturn(Optional.of(user));
        given(passwordEncoder.matches("test1234!", "hashed")).willReturn(true);

        UserDto userDto = userService.login(userLoginRequest);

        assertThat(userDto.email()).isEqualTo("test@test.com");
        assertThat(userDto.nickname()).isEqualTo("seok0630");
    }

    @Test
    @DisplayName(value = "없는 이메일이면 예외")
    void login_email() {
        UserLoginRequest userLoginRequest = new UserLoginRequest("test@test.com", "test1234!");

        given(userRepository.findByEmailAndDeletedAtIsNull(userLoginRequest.email())).willReturn(Optional.empty());

        assertThatThrownBy(() -> userService.login(userLoginRequest)).isInstanceOf(LoginFailedException.class);
    }

    @Test
    @DisplayName(value = "비밀번호가 틀리면 예외")
    void login_password() {
        UserLoginRequest userLoginRequest = new UserLoginRequest("test@test.com", "test1234!");

        User user = new User(userLoginRequest.email(), "seok0630", "hashed");
        given(userRepository.findByEmailAndDeletedAtIsNull(userLoginRequest.email())).willReturn(Optional.of(user));
        given(passwordEncoder.matches("test1234!", "hashed")).willReturn(false);

        assertThatThrownBy(() -> userService.login(userLoginRequest)).isInstanceOf(LoginFailedException.class);
    }

    /** 상세 조회 테스트 **/

    @Test
    @DisplayName(value = "있는 유저면 UserDTO 돌려주기")
    void find_success() {
        UUID userId = UUID.randomUUID();
        User user = new User("test@test.com", "seok0630", "hashed");
        given(userRepository.findByIdAndDeletedAtIsNull(userId)).willReturn(Optional.of(user));

        UserDto userDto = userService.find(userId);

        assertThat(userDto.email()).isEqualTo("test@test.com");
        assertThat(userDto.nickname()).isEqualTo("seok0630");
    }

    @Test
    @DisplayName(value = "없는 유저면 예외")
    void find_not_found() {
        UUID userId = UUID.randomUUID();
        given(userRepository.findByIdAndDeletedAtIsNull(userId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> userService.find(userId)).isInstanceOf(UserNotFoundException.class);
    }

    /** 닉네임 수정 테스트 **/

    @Test
    @DisplayName(value = "본인이면 닉네임이 바뀐 UserDTO 돌려주기")
    void update_success() {
        UUID userId = UUID.randomUUID();
        User user = new User("test@test.com", "seok0630", "hashed");
        given(userRepository.findByIdAndDeletedAtIsNull(userId)).willReturn(Optional.of(user));

        UserDto userDto = userService.update(userId, userId, new UserUpdateRequest("newnick"));

        assertThat(userDto.nickname()).isEqualTo("newnick");
    }

    @Test
    @DisplayName(value = "남의 닉네임을 수정하면 예외")
    void update_forbidden() {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();

        assertThatThrownBy(() -> userService.update(userId, otherUserId, new UserUpdateRequest("newnick")))
                .isInstanceOf(UserForbiddenException.class);
    }

    @Test
    @DisplayName(value = "없는 유저의 닉네임을 수정하면 예외")
    void update_not_found() {
        UUID userId = UUID.randomUUID();
        given(userRepository.findByIdAndDeletedAtIsNull(userId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> userService.update(userId, userId, new UserUpdateRequest("newnick")))
                .isInstanceOf(UserNotFoundException.class);
    }

    /** 논리 삭제 테스트 **/

    @Test
    @DisplayName(value = "삭제할 때 본인이면 논리 삭제 허용")
    void soft_delete_success() {
        UUID userId = UUID.randomUUID();
        User user = new User("test@test.com", "seok0630", "hashed");
        given(userRepository.findByIdAndDeletedAtIsNull(userId)).willReturn(Optional.of(user));

        userService.softDelete(userId, userId);

        assertThat(user.isDeleted()).isTrue();
    }

    @Test
    @DisplayName(value = "남의 계정을 논리 삭제하면 예외")
    void soft_delete_forbidden() {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();

        assertThatThrownBy(() -> userService.softDelete(userId, otherUserId))
                .isInstanceOf(UserForbiddenException.class);
    }

    @Test
    @DisplayName(value = "없는 유저를 논리 삭제하면 예외")
    void soft_delete_not_found() {
        UUID userId = UUID.randomUUID();
        given(userRepository.findByIdAndDeletedAtIsNull(userId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> userService.softDelete(userId, userId))
                .isInstanceOf(UserNotFoundException.class);
    }

    /** 물리 삭제 테스트 **/

    @Test
    @DisplayName(value = "본인이면 댓글·리뷰 데이터를 먼저 정리하고 물리 삭제된다")
    void hard_delete_success() {
        UUID userId = UUID.randomUUID();
        given(userRepository.existsById(userId)).willReturn(true);

        userService.hardDelete(userId, userId);

        // 통계 정리가 유저 삭제보다 먼저 일어나야 한다.
        InOrder inOrder = inOrder(commentRepository, reviewRepository, userRepository);
        inOrder.verify(commentRepository).deleteByUserIdAndDecreaseReviewCommentCounts(userId);
        inOrder.verify(reviewRepository).cleanupUserData(userId);
        inOrder.verify(userRepository).deleteAllByIdInBatch(List.of(userId));
    }

    @Test
    @DisplayName(value = "남의 계정을 물리 삭제하면 예외")
    void hard_delete_forbidden() {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();

        assertThatThrownBy(() -> userService.hardDelete(userId, otherUserId))
                .isInstanceOf(UserForbiddenException.class);
        verifyNoInteractions(commentRepository, reviewRepository);
    }

    @Test
    @DisplayName(value = "없는 유저를 물리 삭제하면 예외")
    void hard_delete_not_found() {
        UUID userId = UUID.randomUUID();
        given(userRepository.existsById(userId)).willReturn(false);

        assertThatThrownBy(() -> userService.hardDelete(userId, userId))
                .isInstanceOf(UserNotFoundException.class);
        verifyNoInteractions(commentRepository, reviewRepository);
        verify(userRepository, never()).deleteAllByIdInBatch(any());
    }

    /** 스케줄러 테스트 **/

    @Test
    @DisplayName(value = "논리 삭제 후 1일이 지난 유저마다 데이터를 정리하고 한 번에 지운다")
    void hard_delete_expired() {
        List<UUID> ids = List.of(UUID.randomUUID(), UUID.randomUUID());
        given(userRepository.findIdsByDeletedAtBefore(any())).willReturn(ids);

        userService.hardDeleteExpired();

        // 저장소에 넘긴 시각이 (오차 1분 추가하고) 지금으로 부터 1일 전 인지 본다.
        ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);
        verify(userRepository).findIdsByDeletedAtBefore(captor.capture());
        assertThat(captor.getValue()).isCloseTo(Instant.now().minus(1, ChronoUnit.DAYS), within(1, ChronoUnit.MINUTES));

        // 유저마다 댓글·리뷰 정리 후, 마지막에 한 번에 삭제
        InOrder inOrder = inOrder(commentRepository, reviewRepository, userRepository);
        inOrder.verify(commentRepository).deleteByUserIdAndDecreaseReviewCommentCounts(ids.get(0));
        inOrder.verify(reviewRepository).cleanupUserData(ids.get(0));
        inOrder.verify(commentRepository).deleteByUserIdAndDecreaseReviewCommentCounts(ids.get(1));
        inOrder.verify(reviewRepository).cleanupUserData(ids.get(1));
        inOrder.verify(userRepository).deleteAllByIdInBatch(ids);
    }

    @Test
    @DisplayName(value = "물리 삭제 대상이 없으면 아무것도 하지 않는다")
    void hard_delete_expired_empty() {
        given(userRepository.findIdsByDeletedAtBefore(any())).willReturn(List.of());

        userService.hardDeleteExpired();

        verifyNoInteractions(commentRepository, reviewRepository);
        verify(userRepository, never()).deleteAllByIdInBatch(any());
    }
}
