package com.deepak.prreview.webhook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@ComponentScan(basePackages = "com.deepak.prreview")
public class PrReviewApplication {

    public static void main(String[] arguments) {
        SpringApplication.run(PrReviewApplication.class, arguments);
    }
}
