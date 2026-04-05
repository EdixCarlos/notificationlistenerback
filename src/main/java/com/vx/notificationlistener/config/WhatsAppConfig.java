package com.vx.notificationlistener.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
@ConfigurationProperties(prefix = "whatsapp")
public class WhatsAppConfig {

    private String botUrl = "http://localhost:3008";
    private String groupId = "";

    public String getBotUrl()  { return botUrl; }
    public void setBotUrl(String botUrl) { this.botUrl = botUrl; }
    public String getGroupId() { return groupId; }
    public void setGroupId(String groupId) { this.groupId = groupId; }

    @Bean
    public WebClient botWebClient() {
        return WebClient.builder()
                .baseUrl(botUrl)
                .defaultHeader("Content-Type", "application/json")
                .build();
    }
}
