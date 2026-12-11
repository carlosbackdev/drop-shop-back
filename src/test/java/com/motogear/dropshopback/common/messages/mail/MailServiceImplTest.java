package com.motogear.dropshopback.common.messages.mail;

import jakarta.mail.Multipart;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class MailServiceImplTest {
    @Test
    void shipmentMailUsesTheSmtpIdentityAndIncludesBothMessageFormats() throws Exception {
        var sender = new CapturingMailSender();
        var service = new MailServiceImpl(sender);
        ReflectionTestUtils.setField(service, "senderName", "MotoGear");
        ReflectionTestUtils.setField(service, "senderAddress", "store@example.com");

        service.sendEmail("buyer@example.com", "Pedido enviado", "Tu pedido ha sido enviado.", "<p>Tu pedido ha sido enviado.</p>");

        sender.message.saveChanges();
        var from = (InternetAddress) sender.message.getFrom()[0];
        assertThat(from.getAddress()).isEqualTo("store@example.com");
        assertThat(from.getPersonal()).isEqualTo("MotoGear");

        var mixed = (Multipart) sender.message.getContent();
        var related = (Multipart) mixed.getBodyPart(0).getContent();
        var alternatives = (Multipart) related.getBodyPart(0).getContent();
        assertThat(alternatives.getBodyPart(0).isMimeType("text/plain")).isTrue();
        assertThat(alternatives.getBodyPart(1).isMimeType("text/html")).isTrue();
    }

    private static class CapturingMailSender extends JavaMailSenderImpl {
        private MimeMessage message;

        @Override
        public void send(MimeMessage message) {
            this.message = message;
        }
    }
}
