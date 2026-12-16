package io.vertx.mutiny.circuitbreaker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Collections;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

import io.vertx.mutiny.core.Vertx;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.Row;
import io.vertx.mutiny.sqlclient.RowSet;
import io.vertx.mutiny.sqlclient.templates.RowMapper;
import io.vertx.mutiny.sqlclient.templates.SqlTemplate;
import io.vertx.pgclient.PgConnectOptions;
import io.vertx.pgclient.PgException;
import io.vertx.sqlclient.PoolOptions;

public class SqlClientTemplateTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    public static PostgreSQLContainer<?> container = new PostgreSQLContainer<>();

    @BeforeAll
    public static void init() {
        container.start();
    }

    @AfterAll
    public static void shutdown() {
        container.stop();
    }

    private Vertx vertx;

    private Pool client;

    @BeforeEach
    public void setUp() {
        vertx = Vertx.vertx();

        PgConnectOptions options = new PgConnectOptions()
                .setPort(container.getMappedPort(5432))
                .setHost(container.getContainerIpAddress())
                .setDatabase(container.getDatabaseName())
                .setUser(container.getUsername())
                .setPassword(container.getPassword());

        client = Pool.pool(vertx, options, new PoolOptions().setMaxSize(5));
    }

    @AfterEach
    public void tearDown() {
        client.close().await().atMost(TIMEOUT);
        vertx.close().await().atMost(TIMEOUT);
    }

    @Test
    public void test() {
        Map<String, Object> parameters = Collections.singletonMap("id", 1);

        assertThatThrownBy(() -> SqlTemplate
                .forQuery(client, "SELECT * FROM users WHERE id=#{id}")
                .executeAndAwait(parameters)).isInstanceOf(PgException.class); // Table not created.
    }

    @Test
    public void testQueryResults() {
        client.query("CREATE TABLE users (id INT, name VARCHAR(255))").execute().await().atMost(TIMEOUT);
        try {
            client.query("INSERT INTO users VALUES (1, 'Ada'), (2, 'Grace')").execute().await().atMost(TIMEOUT);
            Map<String, Object> parameters = Collections.singletonMap("id", 1);

            RowSet<Row> rows = SqlTemplate
                    .forQuery(client, "SELECT name FROM users WHERE id=#{id}")
                    .execute(parameters).await().atMost(TIMEOUT);
            assertThat(rows).singleElement().isInstanceOf(Row.class)
                    .extracting(row -> row.getString("name")).isEqualTo("Ada");

            RowSet<String> names = SqlTemplate
                    .forQuery(client, "SELECT name FROM users WHERE id=#{id}")
                    .mapTo(RowMapper.newInstance(row -> row.getString("name")))
                    .execute(parameters).await().atMost(TIMEOUT);
            assertThat(names.toMulti().collect().asList().await().atMost(TIMEOUT)).containsExactly("Ada");
        } finally {
            client.query("DROP TABLE users").execute().await().atMost(TIMEOUT);
        }
    }

}
