package com.hogar.shared.email;

import java.util.Properties;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Elige el transporte de email: SMTP si hay {@code hogar.mail.smtp.host}, si no el log. Con
 * {@code hogar.mail.require-smtp=true} (perfil prod) arrancar sin SMTP es un error.
 */
@Configuration(proxyBeanMethods = false)
@EnableAsync
@EnableConfigurationProperties(MailProperties.class)
class EmailConfig {

    private static final Logger log = LoggerFactory.getLogger(EmailConfig.class);

    static final String EXECUTOR = "emailExecutor";

    @Bean
    EmailSender emailSender(MailProperties props) {
        MailProperties.Smtp smtp = props.smtp();
        if (smtp.configured()) {
            return new SmtpEmailSender(mailSender(smtp), props.from());
        }
        if (props.requireSmtp()) {
            throw new IllegalStateException("hogar.mail.require-smtp=true pero falta hogar.mail.smtp.host (MAIL_HOST)");
        }
        return new LoggingEmailSender();
    }

    static JavaMailSenderImpl mailSender(MailProperties.Smtp smtp) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(smtp.host());
        sender.setPort(smtp.port());
        sender.setUsername(smtp.username());
        sender.setPassword(smtp.password());
        sender.setDefaultEncoding("UTF-8");
        Properties javaMail = sender.getJavaMailProperties();
        javaMail.put("mail.smtp.auth", String.valueOf(smtp.username() != null && !smtp.username().isBlank()));
        javaMail.put("mail.smtp.starttls.enable", String.valueOf(smtp.starttls()));
        javaMail.put("mail.smtp.starttls.required", String.valueOf(smtp.starttls()));
        javaMail.put("mail.smtp.connectiontimeout", "10000");
        javaMail.put("mail.smtp.timeout", "10000");
        javaMail.put("mail.smtp.writetimeout", "10000");
        return sender;
    }

    /** Pocos hilos y cola acotada: si el SMTP se atasca se descartan emails, no se agota la memoria. */
    @Bean(EXECUTOR)
    Executor emailExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("email-");
        // Cola llena: se descarta y se registra. Lanzar aquí rompería la respuesta de una petición ya confirmada.
        executor.setRejectedExecutionHandler((task, pool) -> log.error("Cola de emails llena: email descartado"));
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        executor.initialize();
        return executor;
    }
}
