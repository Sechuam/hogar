package com.hogar.invoice.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Almacenamiento en S3 o compatible ({@code hogar.storage.s3.*}). Solo se exige si
 * {@code hogar.storage.type=s3}.
 *
 * @param endpoint  URL del proveedor (Railway, Cloudflare R2, MinIO…); vacío = AWS
 * @param region    región; muchos proveedores compatibles usan {@code auto}
 * @param pathStyle {@code true} si el proveedor no admite el bucket en el nombre de host (MinIO)
 */
@ConfigurationProperties("hogar.storage.s3")
public record S3StorageProperties(String bucket, String endpoint, @DefaultValue("auto") String region,
                                  String accessKey, String secretKey, boolean pathStyle) {

    /** Falla al arrancar, y no al subir la primera factura, si falta algo. */
    public void requireConfigured() {
        require(bucket, "bucket", "S3_BUCKET");
        require(region, "region", "S3_REGION");
        require(accessKey, "access-key", "S3_ACCESS_KEY");
        require(secretKey, "secret-key", "S3_SECRET_KEY");
    }

    private static void require(String value, String property, String variable) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("hogar.storage.type=s3 pero falta hogar.storage.s3." + property
                    + " (" + variable + ")");
        }
    }

    @Override
    public String toString() {
        return "S3StorageProperties[bucket=" + bucket + ", endpoint=" + endpoint + ", region=" + region + "]";
    }
}
