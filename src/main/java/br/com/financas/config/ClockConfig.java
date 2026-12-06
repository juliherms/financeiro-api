package br.com.financas.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Clock injetável: nunca usar LocalDate.now() diretamente nas regras de negócio. */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock(@Value("${financas.timezone}") String timezone) {
        return Clock.system(ZoneId.of(timezone));
    }
}
