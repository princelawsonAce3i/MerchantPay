package com.ace3i.merchantpay;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
// Les dépôts sont déclarés au plus près de leur entité (interfaces imbriquées).
@EnableJpaRepositories(considerNestedRepositories = true)
@ConfigurationPropertiesScan
public class MerchantPayApplication {

    public static void main(String[] args) {
        SpringApplication.run(MerchantPayApplication.class, args);
    }
}
