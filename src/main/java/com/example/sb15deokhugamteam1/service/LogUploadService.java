package com.example.sb15deokhugamteam1.service;

import com.example.sb15deokhugamteam1.storage.ImageStorage;
import com.example.sb15deokhugamteam1.storage.StorageProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 날짜별 로그 파일을 S3에 올리는 서비스.
 * <p>
 * 로그 파일은 logback-spring.xml이 만든다(배포 환경 prod에서만). 날짜가 바뀌면 기록 중이던 deokhugam.log가
 * deokhugam.2026-11-19.log처럼 날짜가 붙은 파일로 바뀌는데, 이 서비스가 그 파일 하나를 읽어 올린다.
 * <p>
 * 업로드는 도서 파트가 만든 보관소(ImageStorage)를 그대로 쓴다. 이름은 "이미지"지만 키·바이트·콘텐츠 타입만
 * 받으므로 로그 파일도 올릴 수 있다. 다른 파트의 코드는 바꾸지 않는다.
 * <p>
 * 올리는 위치(S3 키)는 logs/날짜/서버 이름/파일 이름이다. 서버가 여러 대여도 서로 덮어쓰지 않고,
 * 같은 날짜를 다시 올려도 같은 키에 덮어쓸 뿐이라 결과가 같다.
 */
@Slf4j
@Service
public class LogUploadService {

    // logback-spring.xml의 날짜별 파일 이름(deokhugam.yyyy-MM-dd.log)과 같아야 한다
    static final String LOG_FILE_PREFIX = "deokhugam.";
    static final String LOG_FILE_SUFFIX = ".log";

    // S3 키는 logs/ 아래에 둔다. 버킷에서 공개하는 경로는 books/뿐이라 로그는 공개되지 않는다
    static final String KEY_PREFIX = "logs/";
    static final String CONTENT_TYPE = "text/plain; charset=UTF-8";

    private final ImageStorage imageStorage;
    private final StorageProperties storageProperties;
    private final Path logDir;
    private final String instanceName;

    /**
     * @param logDir       로그 폴더. logback-spring.xml과 같은 환경변수 LOG_DIR을 쓰고, 없으면 ./logs
     * @param instanceName 서버 이름. 컨테이너의 HOSTNAME을 쓰고, 없으면(로컬) local
     */
    public LogUploadService(ImageStorage imageStorage,
                            StorageProperties storageProperties,
                            @Value("${LOG_DIR:logs}") String logDir,
                            @Value("${HOSTNAME:local}") String instanceName) {
        this.imageStorage = imageStorage;
        this.storageProperties = storageProperties;
        this.logDir = Path.of(logDir);
        this.instanceName = instanceName;
    }

    /**
     * 해당 날짜의 로그 파일을 S3에 올린다. 올렸으면 true, 올릴 게 없어서 건너뛰었으면 false.
     * 업로드에 실패하면 예외를 그대로 던진다(실패 처리는 호출한 스케줄러가 맡는다).
     */
    public boolean uploadLogOf(LocalDate date) {
        // S3가 없으면 보관소가 로컬 폴더가 되고, 그 폴더는 /files/** 주소로 공개된다. 로그가 노출되므로 올리지 않는다
        if (!storageProperties.s3().enabled()) {
            log.info("S3가 설정되지 않아 로그 업로드를 건너뜀: date={}", date);
            return false;
        }

        Path file = logDir.resolve(LOG_FILE_PREFIX + date + LOG_FILE_SUFFIX);
        if (!Files.isRegularFile(file)) {
            // 파일 로그를 쓰지 않는 환경(prod가 아님)이거나, 그날 서버가 꺼져 있던 경우
            log.info("업로드할 로그 파일이 없음: file={}", file);
            return false;
        }

        // 로그 파일이 매우 커지면 한 번에 읽는 대신 gzip 압축 후 업로드하는 방안
        byte[] bytes = read(file);
        String key = KEY_PREFIX + date + "/" + instanceName + "/" + file.getFileName();
        imageStorage.upload(key, bytes, CONTENT_TYPE);
        log.info("로그 파일 S3 업로드: key={}, bytes={}", key, bytes.length);
        return true;
    }

    // 파일 전체를 읽는다. 읽기에 실패하면 어떤 파일인지 알 수 있게 예외 메시지에 경로를 담는다
    private byte[] read(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException("로그 파일을 읽을 수 없습니다: " + file, e);
        }
    }
}
