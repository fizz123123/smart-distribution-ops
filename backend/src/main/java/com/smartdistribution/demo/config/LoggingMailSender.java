package com.smartdistribution.demo.config;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * 建 demo 資料時用的寄信元件：不連線寄信，只寫 log
 */
@Slf4j
public class LoggingMailSender extends JavaMailSenderImpl {

    @Override
    protected void doSend(MimeMessage[] mimeMessages, Object[] originalMessages) {
        for (MimeMessage message : mimeMessages) {
            try {
                log.debug("demo 資料不寄信：{}", message.getSubject());
            } catch (MessagingException exception) {
                log.debug("demo 資料不寄信");
            }
        }
    }
}
