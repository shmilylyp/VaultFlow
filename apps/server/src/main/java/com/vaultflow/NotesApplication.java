package com.vaultflow;

import com.vaultflow.config.EnvFileLoader;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class NotesApplication {
    public static void main(String[] args) {
        EnvFileLoader.load();
        SpringApplication.run(NotesApplication.class, args);
    }
}
