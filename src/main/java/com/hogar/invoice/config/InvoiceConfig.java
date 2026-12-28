package com.hogar.invoice.config;

import com.hogar.invoice.storage.LocalFileSystemStorage;
import com.hogar.invoice.storage.LocalStorageProperties;
import com.hogar.invoice.storage.S3Storage;
import com.hogar.invoice.storage.S3StorageProperties;
import com.hogar.invoice.storage.StorageService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cableado de facturas. Los servicios dependen solo de {@link StorageService};
 * {@code hogar.storage.type} elige entre disco local ({@code local}, por defecto) y {@code s3}.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({InvoiceProperties.class, LocalStorageProperties.class, S3StorageProperties.class})
class InvoiceConfig {

    @Bean
    @ConditionalOnProperty(name = "hogar.storage.type", havingValue = "local", matchIfMissing = true)
    StorageService localStorage(LocalStorageProperties properties) {
        return new LocalFileSystemStorage(properties.baseDir());
    }

    @Bean
    @ConditionalOnProperty(name = "hogar.storage.type", havingValue = "s3")
    StorageService s3Storage(S3StorageProperties properties) {
        return new S3Storage(properties);
    }
}
