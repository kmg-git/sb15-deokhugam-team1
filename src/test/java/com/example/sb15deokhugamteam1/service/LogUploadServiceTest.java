package com.example.sb15deokhugamteam1.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.example.sb15deokhugamteam1.storage.ImageStorage;
import com.example.sb15deokhugamteam1.storage.ImageUploadException;
import com.example.sb15deokhugamteam1.storage.StorageProperties;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 날짜별 로그 파일을 S3에 올리는 서비스를 확인한다.
// 진짜 S3와 진짜 로그 폴더를 쓰지 않는다: 보관소(ImageStorage)는 가짜(Mock)로 두고,
// 로그 파일은 테스트마다 새로 만들어지고 끝나면 지워지는 임시 폴더(@TempDir)에 만든다.
@ExtendWith(MockitoExtension.class)
public class LogUploadServiceTest {

    private static final LocalDate DATE = LocalDate.of(2026, 11, 19);
    private static final String INSTANCE = "task-1";

    // logback-spring.xml이 만드는 날짜별 파일 이름(deokhugam.yyyy-MM-dd.log)과 같아야 한다
    private static final String LOG_FILE_NAME = "deokhugam.2026-11-19.log";
    // S3 키: logs/날짜/서버 이름/파일 이름
    private static final String EXPECTED_KEY = "logs/2026-11-19/task-1/deokhugam.2026-11-19.log";
    private static final String EXPECTED_CONTENT_TYPE = "text/plain; charset=UTF-8";

    // 버킷이 있으면 S3 사용, 없으면 로컬 폴더 보관소(AWS 키 없이 개발할 때)
    private static final StorageProperties S3_ENABLED =
            new StorageProperties(new StorageProperties.S3("test-bucket", "ap-northeast-2"), null);
    private static final StorageProperties S3_DISABLED = new StorageProperties(null, null);

    @TempDir
    Path logDir;

    @Mock
    ImageStorage imageStorage;

    @Test
    @DisplayName("요청한 날짜의 로그 파일을 읽어 날짜·서버 이름이 들어간 키로 올리고 true를 돌려준다.")
    void uploadsLogFileOfGivenDate() throws IOException {
        // 한글이 깨지지 않고 그대로 올라가는지도 함께 확인한다
        byte[] content = "2026-11-19 00:00:01.000 INFO  [-] [-] c.e.Test - 한글 로그\n".getBytes(StandardCharsets.UTF_8);
        Files.write(logDir.resolve(LOG_FILE_NAME), content);

        boolean uploaded = serviceWith(S3_ENABLED).uploadLogOf(DATE);

        assertThat(uploaded) .isTrue();
        ArgumentCaptor<byte[]> bytes = ArgumentCaptor.forClass(byte[].class);
        then(imageStorage).should().upload(eq(EXPECTED_KEY), bytes.capture(), eq(EXPECTED_CONTENT_TYPE));
        assertThat(bytes.getValue()).isEqualTo(content);
    }

    @Test
    @DisplayName("다른 날짜의 파일이나 오늘 쓰고 있는 파일(deokhugam.log)은 올리지 않는다.")
    void uploadsOnlyTheRequestedDate() throws IOException {

        // 어제 파일 외에, 그저께 파일과 아직 기록 중인 오늘 파일이 같은 폴더에 있는 상황
        Files.writeString(logDir.resolve(LOG_FILE_NAME), "어제");
        Files.writeString(logDir.resolve("deokhugam.2026-11-18.log"), "그저께");
        Files.writeString(logDir.resolve("deokhugam.log"), "오늘(기록 중)");

        serviceWith(S3_ENABLED).uploadLogOf(DATE);

        then(imageStorage).should().upload(eq(EXPECTED_KEY), any(byte[].class), anyString());
        then(imageStorage).shouldHaveNoMoreInteractions();
    }

    @Test
    @DisplayName("그 날짜의 로그 파일이 없으면올리지 않고 false를 돌려준다.")
    void doesNothingWhenLogFileIsMissing() {

        // 개발 환경처럼 파일 로그가 없거나, 서버가 그날 꺼져 있던 경우
        boolean uploaded = serviceWith(S3_ENABLED).uploadLogOf(DATE);

        assertThat(uploaded).isFalse();
        then(imageStorage).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("S3가 설정되지 않았으면 로그 파일이 있어도 올리지 않는다.")
    void skipsWhenS3IsNotConfigured() throws IOException {
        Files.writeString(logDir.resolve(LOG_FILE_NAME), "로그");

        boolean uploaded = serviceWith(S3_DISABLED).uploadLogOf(DATE);

        // 로컬 보관소에 저장하면 /files/** 주소로 누구나 읽을 수 있어 로그가 노출되므로, 이때는 올리지 않는다
        assertThat(uploaded).isFalse();
        then(imageStorage).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("업로드에 실패하면 예외를 그대로 던져 호출한 쪽이 알 수 있게 한다.")
    void propagatesUploadFailure() throws IOException {
        Files.writeString(logDir.resolve(LOG_FILE_NAME), "로그");
        given(imageStorage.upload(anyString(), any(byte[].class), anyString()))
                .willThrow(new ImageUploadException(EXPECTED_KEY, new IllegalStateException("S3 오류")));

        // 실패를 삼키지 않는다. 로그를 남기고 다음 날 다시 실행하는 일은 스케줄러가 맡는다
        assertThatThrownBy(() -> serviceWith(S3_ENABLED).uploadLogOf(DATE))
                .isInstanceOf(ImageUploadException.class);
    }

    // 서비스는 스프링 없이 직접 만든다. 로그 폴더는 임시 폴더, 서버 이름은 고정값을 넣는다
    private LogUploadService serviceWith(StorageProperties properties) {
        return new LogUploadService(imageStorage, properties, logDir.toString(), INSTANCE);
    }
}
