package org.example;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootApplication
public class CsvImporterApplication {
    public static void main(String[] args) {
        // we must set WebApplicationType.NONE so it runs as a console app
        SpringApplication app = new SpringApplication(CsvImporterApplication.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.run(args);
    }
}

