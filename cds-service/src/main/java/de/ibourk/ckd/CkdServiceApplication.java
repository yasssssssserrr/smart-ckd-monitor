package de.ibourk.ckd;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class CkdServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CkdServiceApplication.class, args);
    }
}
