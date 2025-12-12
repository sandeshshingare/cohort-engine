package com.cred.cohort.admin;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan(basePackages = "com.cred.cohort")
public class CohortAdminApplication {

    public static void main(String[] args) {
        SpringApplication.run(CohortAdminApplication.class, args);
    }
}

