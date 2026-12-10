package io.vertx.mutiny.mysql;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;

import io.vertx.mutiny.core.Vertx;
import io.vertx.mutiny.mysqlclient.MySQLClient;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.Row;
import io.vertx.mutiny.sqlclient.RowSet;
import io.vertx.mutiny.sqlclient.RowSetMappingTest;
import io.vertx.mutiny.sqlclient.Tuple;
import io.vertx.mysqlclient.MySQLConnectOptions;
import io.vertx.sqlclient.PoolOptions;

public class MySqlRowSetMappingTest extends RowSetMappingTest {
    private static final String MYSQL_ROOT_PASSWORD = "my-secret-pw";
    private static final String MYSQL_DATABASE = "test";

    public static GenericContainer<?> container = new GenericContainer<>("mysql:8")
            .withExposedPorts(3306)
            .withEnv("MYSQL_ROOT_PASSWORD", MYSQL_ROOT_PASSWORD)
            .withEnv("MYSQL_DATABASE", MYSQL_DATABASE);

    private Vertx vertx;

    @BeforeAll
    public static void init() {
        container.start();
    }

    @AfterAll
    public static void shutdown() {
        container.stop();
    }

    @BeforeEach
    public void setUp() {
        vertx = Vertx.vertx();

        MySQLConnectOptions options = new MySQLConnectOptions()
                .setPort(container.getMappedPort(3306))
                .setHost(container.getContainerIpAddress())
                .setDatabase(MYSQL_DATABASE)
                .setUser("root")
                .setPassword(MYSQL_ROOT_PASSWORD);

        pool = Pool.pool(vertx, options, new PoolOptions());

        initDb();
    }

    @AfterEach
    public void tearDown() {
        pool.closeAndAwait();
        vertx.closeAndAwait();
    }

    @Override
    protected String selectNameByParameterSql() {
        return "select firstname from folks where firstname = ?";
    }

    @Test
    public void propertyOfRowSet() {
        pool.query("drop table if exists numbered").executeAndAwait();
        pool.query("create table numbered (id int not null auto_increment primary key, label varchar(255))")
                .executeAndAwait();

        RowSet<Row> rows = pool.preparedQuery("insert into numbered (label) values (?)")
                .executeAndAwait(Tuple.of("first"));

        assertThat(rows.property(MySQLClient.LAST_INSERTED_ID)).isEqualTo(1L);
    }
}
