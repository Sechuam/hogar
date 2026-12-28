package com.hogar.shared.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

/**
 * En producción, comprueba que están todas las variables obligatorias antes de crear ningún bean, y falla
 * diciendo cuáles faltan (D-076). No basta con omitir el valor por defecto en el YAML: Spring Boot deja el
 * texto {@code ${VARIABLE}} tal cual en las {@code @ConfigurationProperties} y la aplicación arrancaría mal.
 */
@Configuration(proxyBeanMethods = false)
@Profile("prod")
class ProductionRequirements {

    private static final List<String> REQUIRED = List.of("DB_URL", "DB_USERNAME", "DB_PASSWORD", "JWT_SECRET",
            "CLIENT_IP_HEADER", "MAIL_HOST", "MAIL_FROM", "APP_PUBLIC_URL");
    private static final List<String> REQUIRED_FOR_S3 = List.of("S3_BUCKET", "S3_ACCESS_KEY", "S3_SECRET_KEY");

    @Bean
    static BeanFactoryPostProcessor productionRequirementsCheck(Environment environment) {
        return beanFactory -> verify(environment);
    }

    static void verify(Environment environment) {
        List<String> required = new ArrayList<>(REQUIRED);
        if ("s3".equals(environment.getProperty("hogar.storage.type"))) {
            required.addAll(REQUIRED_FOR_S3);
        }
        List<String> missing = required.stream()
                .filter(name -> environment.getProperty(name, "").isBlank())
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Faltan variables de entorno obligatorias en producción: "
                    + String.join(", ", missing) + ". Ver docs/DEPLOY.md");
        }
        if (!environment.getProperty("APP_PUBLIC_URL", "").startsWith("https://")) {
            throw new IllegalStateException("APP_PUBLIC_URL debe empezar por https:// en producción");
        }
    }
}
