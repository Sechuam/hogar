package com.hogar.invoice.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hogar.invoice.service.FileTooLargeException;
import com.hogar.invoice.service.content.MeteredInputStream;
import com.hogar.support.S3Mock;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Mismo contrato que {@link LocalFileSystemStorageTest}, contra un servicio S3 compatible real por HTTP. */
class S3StorageIT {

    private final S3Storage storage = new S3Storage(S3Mock.properties());
    private final String key = UUID.randomUUID().toString();

    @Test
    void roundTripOfALargeFileAndIdempotentDelete() throws IOException {
        byte[] content = new byte[3 * 1024 * 1024 + 7];
        new Random(1).nextBytes(content);

        storage.store(key, new ByteArrayInputStream(content));

        try (InputStream in = storage.open(key)) {
            assertThat(in.readAllBytes()).isEqualTo(content);
        }
        storage.delete(key);
        storage.delete(key);
        assertThatThrownBy(() -> storage.open(key)).isInstanceOf(FileNotFoundException.class);
    }

    @Test
    void existingKeyIsNeverOverwritten() throws IOException {
        storage.store(key, new ByteArrayInputStream(new byte[] {1}));

        assertThatThrownBy(() -> storage.store(key, new ByteArrayInputStream(new byte[] {2})))
                .isInstanceOf(FileAlreadyExistsException.class);

        try (InputStream in = storage.open(key)) {
            assertThat(in.readAllBytes()).containsExactly(1);
        }
    }

    @Test
    void uploadThatExceedsTheLimitCreatesNoObject() {
        MeteredInputStream metered = new MeteredInputStream(new ByteArrayInputStream(new byte[4097]), 4096);

        assertThatThrownBy(() -> storage.store(key, metered)).isInstanceOf(FileTooLargeException.class);
        assertThatThrownBy(() -> storage.open(key)).isInstanceOf(FileNotFoundException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"../x", "factura.pdf", "1-2-3-4-5", "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE"})
    void rejectsKeysThatAreNotCanonicalUuids(String bad) {
        assertThatThrownBy(() -> storage.store(bad, InputStream.nullInputStream()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.open(bad)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.delete(bad)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void serviceFailuresAreIoExceptions() {
        try (S3Storage wrongBucket = new S3Storage(new S3StorageProperties("no-existe", S3Mock.endpoint(), "auto",
                "a", "b", true));
             S3Storage down = new S3Storage(new S3StorageProperties("x", "http://localhost:1", "auto", "a", "b", true))) {
            assertThatThrownBy(() -> wrongBucket.store(key, new ByteArrayInputStream(new byte[1])))
                    .isInstanceOf(IOException.class);
            assertThatThrownBy(() -> down.open(key)).isInstanceOf(IOException.class);
            assertThatThrownBy(() -> down.delete(key)).isInstanceOf(IOException.class);
        }
    }

    @Test
    void incompleteConfigurationFailsAtStartup() {
        assertThatThrownBy(() -> new S3Storage(new S3StorageProperties(" ", null, "auto", "a", "b", false)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("S3_BUCKET");
        assertThatThrownBy(() -> new S3Storage(new S3StorageProperties("b", null, "auto", "a", null, false)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("S3_SECRET_KEY");
        assertThat(S3Mock.properties().toString()).doesNotContain("secreto");
        new S3Storage(new S3StorageProperties("b", null, "eu-west-1", "a", "b", false)).close();
    }
}
