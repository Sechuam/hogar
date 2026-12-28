package com.hogar.support;

import com.hogar.invoice.storage.S3StorageProperties;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/** S3 compatible en un contenedor compartido por la JVM, con el bucket ya creado. */
public final class S3Mock {

    public static final String BUCKET = "facturas";
    private static final int PORT = 9090;

    private static final GenericContainer<?> CONTAINER = new GenericContainer<>("adobe/s3mock:4.9.1")
            .withEnv("COM_ADOBE_TESTING_S3MOCK_STORE_INITIAL_BUCKETS", BUCKET)
            .withExposedPorts(PORT)
            .waitingFor(Wait.forLogMessage(".*Started S3MockApplication.*", 1));

    static {
        CONTAINER.start();
    }

    private S3Mock() {
    }

    public static String endpoint() {
        return "http://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(PORT);
    }

    public static S3StorageProperties properties() {
        return new S3StorageProperties(BUCKET, endpoint(), "auto", "clave", "secreto", true);
    }
}
