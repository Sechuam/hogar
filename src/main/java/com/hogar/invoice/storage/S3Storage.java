package com.hogar.invoice.storage;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/**
 * {@link StorageService} sobre S3 o un servicio compatible. Cada factura es un objeto privado
 * {@code invoices/<uuid>}; siempre se descarga a través de la API, que comprueba la membresía.
 *
 * <p>El contenido pasa antes por un fichero temporal: S3 necesita saber el tamaño y, si la subida del
 * cliente falla o supera el máximo a mitad, no llega a crearse ningún objeto.
 */
public class S3Storage implements StorageService, AutoCloseable {

    private static final String PREFIX = "invoices/";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration SOCKET_TIMEOUT = Duration.ofSeconds(20);

    private final S3Client client;
    private final String bucket;

    public S3Storage(S3StorageProperties props) {
        props.requireConfigured();
        S3ClientBuilder builder = S3Client.builder()
                .region(Region.of(props.region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(props.accessKey(), props.secretKey())))
                .forcePathStyle(props.pathStyle())
                // Los proveedores compatibles no siempre admiten los checksums que el SDK añade por defecto.
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .httpClientBuilder(UrlConnectionHttpClient.builder()
                        .connectionTimeout(CONNECT_TIMEOUT).socketTimeout(SOCKET_TIMEOUT));
        if (props.endpoint() != null && !props.endpoint().isBlank()) {
            builder.endpointOverride(URI.create(props.endpoint()));
        }
        this.client = builder.build();
        this.bucket = props.bucket();
    }

    @Override
    public void store(String key, InputStream content) throws IOException {
        String object = objectKey(key);
        Path temp = Files.createTempFile("hogar-upload-", ".tmp");
        try {
            Files.copy(content, temp, StandardCopyOption.REPLACE_EXISTING);
            // Como en disco: comprobación previa. Las claves son UUID aleatorios, la carrera no es alcanzable.
            if (exists(object)) {
                throw new FileAlreadyExistsException(key);
            }
            client.putObject(r -> r.bucket(bucket).key(object), RequestBody.fromFile(temp));
        } catch (SdkException e) {
            throw new IOException("Cannot store object in S3", e);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @Override
    public InputStream open(String key) throws IOException {
        String object = objectKey(key);
        try {
            return client.getObject(r -> r.bucket(bucket).key(object));
        } catch (NoSuchKeyException e) {
            FileNotFoundException notFound = new FileNotFoundException(key);
            notFound.initCause(e);
            throw notFound;
        } catch (SdkException e) {
            throw new IOException("Cannot read object from S3", e);
        }
    }

    /** Borrar un objeto inexistente no es un error en S3: ya es idempotente. */
    @Override
    public void delete(String key) throws IOException {
        String object = objectKey(key);
        try {
            client.deleteObject(r -> r.bucket(bucket).key(object));
        } catch (SdkException e) {
            throw new IOException("Cannot delete object from S3", e);
        }
    }

    @Override
    public void close() {
        client.close();
    }

    private boolean exists(String object) {
        try {
            client.headObject(r -> r.bucket(bucket).key(object));
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        }
    }

    private static String objectKey(String key) {
        return PREFIX + StorageKeys.require(key);
    }
}
