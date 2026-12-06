package ma.kulha.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import javax.sql.DataSource;
import ma.kulha.support.AbstractApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class DatabaseConnectionRecoveryIntegrationTest extends AbstractApiIntegrationTest {
    @Autowired
    DataSource dataSource;

    @Test
    void pooledDatasourceEvictsAnAbortedConnectionAndAcquiresANewOne() throws Exception {
        Connection interrupted = dataSource.getConnection();
        interrupted.abort(Runnable::run);
        assertThat(interrupted.isClosed()).isTrue();

        try (Connection recovered = dataSource.getConnection();
             Statement statement = recovered.createStatement();
             ResultSet result = statement.executeQuery("SELECT 1")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getInt(1)).isEqualTo(1);
        }
    }
}
