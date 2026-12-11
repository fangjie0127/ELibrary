package com.example.elibrary;

import java.time.Period;

import com.example.elibrary.common.LibraryProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ELibraryApplicationTests {

    private final LibraryProperties properties;

    @Autowired
    ELibraryApplicationTests(LibraryProperties properties) {
        this.properties = properties;
    }

    @Test
    void contextLoads() {
    }

    @Test
    void shouldBindLoanPolicyFromConfiguration() {
        assertThat(properties.loan().maxActive()).isEqualTo(5);
        assertThat(properties.loan().period()).isEqualTo(Period.parse("P14D"));
    }

}
