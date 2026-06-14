package com.expensetracker.service;

import com.expensetracker.util.AppConfig;

import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import java.util.Properties;

/**
 * Sends transactional emails through an SMTP relay.
 */
public class SmtpEmailService implements EmailService {

    private final Session session;
    private final String fromEmail;
    private final String fromName;
    private final String replyTo;

    public SmtpEmailService() {
        String host = AppConfig.get("smtp.host", "");
        String port = AppConfig.get("smtp.port", "587");
        String username = AppConfig.get("smtp.username", "");
        String password = AppConfig.get("smtp.password", "");
        this.fromEmail = AppConfig.get("smtp.fromEmail", username);
        this.fromName = AppConfig.get("smtp.fromName", "Smart Expense Tracker");
        this.replyTo = AppConfig.get("smtp.replyTo", this.fromEmail);
        String auth = AppConfig.get("smtp.auth", "true");
        String startTls = AppConfig.get("smtp.starttls", "true");
        String sslEnable = AppConfig.get("smtp.ssl", "false");

        if (host.isBlank() || fromEmail.isBlank()) {
            throw new IllegalStateException("SMTP is not configured");
        }

        Properties props = new Properties();
        props.put("mail.smtp.host", host);
        props.put("mail.smtp.port", port);
        props.put("mail.smtp.auth", auth);
        props.put("mail.smtp.starttls.enable", startTls);
        props.put("mail.smtp.ssl.enable", sslEnable);

        boolean useAuth = Boolean.parseBoolean(auth) && !username.isBlank();
        if (useAuth) {
            this.session = Session.getInstance(props, new Authenticator() {
                @Override
                protected PasswordAuthentication getPasswordAuthentication() {
                    return new PasswordAuthentication(username, password);
                }
            });
        } else {
            this.session = Session.getInstance(props);
        }
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public void sendPasswordResetEmail(String toEmail, String resetUrl, long ttlMinutes) throws Exception {
        MimeMessage msg = new MimeMessage(session);
        msg.setFrom(new InternetAddress(fromEmail, fromName));
        msg.setRecipients(Message.RecipientType.TO, InternetAddress.parse(toEmail, false));
        if (replyTo != null && !replyTo.isBlank()) {
            msg.setReplyTo(new InternetAddress[]{new InternetAddress(replyTo)});
        }
        msg.setSubject("Reset your Smart Expense Tracker password", "UTF-8");

        String body = "Hello,\n\n"
                + "We received a request to reset your password.\n"
                + "Use the link below to set a new password:\n\n"
                + resetUrl + "\n\n"
                + "This link expires in " + ttlMinutes + " minutes and can be used only once.\n"
                + "If you did not request this, you can ignore this email.\n\n"
                + "- Smart Expense Tracker";

        msg.setText(body, "UTF-8");
        Transport.send(msg);
    }
}
