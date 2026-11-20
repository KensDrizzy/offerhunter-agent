package com.git.hui.jobclaw.web.config.init;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class OcDataSourceInitializerTest {
    // AIDEV-NOTE: AI-GENERATED 复现 EnvironmentAware 早于属性注入的真实生命周期。
    @Test
    void createsConfiguredDatabaseBeforeValueInjection() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet rows = mock(ResultSet.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(rows);

        try (var driver = mockStatic(DriverManager.class)) {
            driver.when(() -> DriverManager.getConnection(anyString(), anyString(), anyString()))
                    .thenReturn(connection);
            new OcDataSourceInitializer().setEnvironment(environment("jobclaw_fresh"));
            verify(statement).executeQuery(
                    "select schema_name from information_schema.schemata where schema_name = 'jobclaw_fresh'");
            verify(statement).execute("CREATE DATABASE IF NOT EXISTS `jobclaw_fresh`");
            verify(connection).close();
        }
    }

    @Test
    void rejectsInvalidDatabaseNameBeforeConnecting() {
        try (var driver = mockStatic(DriverManager.class)) {
            assertThrows(IllegalArgumentException.class,
                    () -> new OcDataSourceInitializer().setEnvironment(environment("bad`name")));
            driver.verifyNoInteractions();
        }
    }

    private MockEnvironment environment(String database) {
        return new MockEnvironment()
                .withProperty("jobclaw.database.name", database)
                .withProperty("spring.datasource.url", "jdbc:mysql://localhost:3306/" + database)
                .withProperty("spring.datasource.username", "test")
                .withProperty("spring.datasource.password", "test");
    }
}
