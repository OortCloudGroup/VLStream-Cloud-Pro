package com.ruoyi.vlstream.pro.iot.notify;

import cn.hutool.json.JSONObject;
import com.ruoyi.vlstream.pro.iot.service.IotSecurityGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import javax.mail.*;
import javax.mail.internet.*;
import java.net.URI;
import java.util.Properties;

@Component
@RequiredArgsConstructor
public class SmtpAlertSender {
    private final IotSecurityGuard guard;

    public void send(String endpoint, JSONObject config, String password, String title, String content) throws Exception {
        String address = config.getStr("host", endpoint);
        if (address == null || address.trim().isEmpty()) throw new IllegalArgumentException("SMTP host missing");
        URI uri = URI.create(address.contains("://") ? address : "smtp://" + address);
        String host = uri.getHost();
        int port = config.getInt("port", uri.getPort() > 0 ? uri.getPort() : 587);
        guard.validateInfraEndpoint(host, port, "SMTP", false);
        Properties props = new Properties();
        props.setProperty("mail.smtp.starttls.enable", "true");
        props.setProperty("mail.smtp.starttls.required", "true");
        props.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        for (String key : new String[]{"timeout", "connectiontimeout", "writetimeout"}) props.setProperty("mail.smtp." + key, "5000");
        Session session = Session.getInstance(props);
        MimeMessage message = new MimeMessage(session);
        message.setFrom(new InternetAddress(config.getStr("from"), true));
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(config.getStr("to"), true));
        message.setSubject(title, "UTF-8");
        message.setText(content, "UTF-8");
        try (Transport transport = session.getTransport("smtp")) {
            transport.connect(host, port, config.getStr("username"), password.isEmpty() ? null : password);
            transport.sendMessage(message, message.getAllRecipients());
        }
    }
}
