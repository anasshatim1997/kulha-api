package ma.kulha.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import ma.kulha.support.AbstractApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class DatabaseConnectionRecoveryIntegrationTest extends AbstractApiIntegrationTest {
    @Autowired
    DataSource dataSource;

    @Test
    void pooledDatasourceEvictsTerminatedPostgresConnectionAndAcquiresANewOne() throws Exception {
        long interruptedBackendPid;
        try (Connection interrupted = dataSource.getConnection()) {
            try (Statement statement = interrupted.createStatement();
                 ResultSet result = statement.executeQuery("SELECT pg_backend_pid()")) {
                assertThat(result.next()).isTrue();
                interruptedBackendPid = result.getLong(1);
            }

            try (Connection terminator = dataSource.getConnection();
                 PreparedStatement terminate = terminator.prepareStatement("SELECT pg_terminate_backend(?)")) {
                terminate.setInt(1, Math.toIntExact(interruptedBackendPid));
                try (ResultSet terminated = terminate.executeQuery()) {
                    assertThat(terminated.next()).isTrue();
                    assertThat(terminated.getBoolean(1)).isTrue();
                }
            }

            SQLException connectionLost;
            try (Statement failedStatement = interrupted.createStatement()) {
                connectionLost = assertThrows(SQLException.class,
                        () -> failedStatement.executeQuery("SELECT 1"));
            }
            assertThat(connectionLost.getSQLState()).isEqualTo("57P01");
        }

        try (Connection recovered = dataSource.getConnection();
             Statement statement = recovered.createStatement();
             ResultSet result = statement.executeQuery("SELECT pg_backend_pid(), 1")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getLong(1)).isNotEqualTo(interruptedBackendPid);
            assertThat(result.getInt(2)).isEqualTo(1);
        }
    }
}
