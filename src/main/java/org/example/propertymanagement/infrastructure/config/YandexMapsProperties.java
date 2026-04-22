package org.example.propertymanagement.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.yandex")
public record YandexMapsProperties(
        String mapsApiKey
) {
}
