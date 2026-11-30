package dev.chainstitch;

import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

class P1SmokeTest {

    @Test
    void h2IsAvailable() throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:h2:mem:p1;DB_CLOSE_DELAY=-1");
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT 1")) {
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(1);
        }
    }
}
