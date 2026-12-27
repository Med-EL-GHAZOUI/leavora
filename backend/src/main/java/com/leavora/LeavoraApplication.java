package com.leavora;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class LeavoraApplication {
    public static void main(String[] args) {
        SpringApplication.run(LeavoraApplication.class, args);
    }
}
