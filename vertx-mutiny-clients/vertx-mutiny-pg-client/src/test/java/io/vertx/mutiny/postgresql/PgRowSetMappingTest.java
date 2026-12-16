package io.vertx.mutiny.postgresql;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

import io.vertx.mutiny.core.Vertx;
import io.vertx.mutiny.sqlclient.Cursor;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.Row;
import io.vertx.mutiny.sqlclient.RowSet;
import io.vertx.mutiny.sqlclient.SqlConnection;
import io.vertx.mutiny.sqlclient.Transaction;
import io.vertx.mutiny.sqlclient.Tuple;
import io.vertx.pgclient.PgConnectOptions;
import io.vertx.sqlclient.PoolOptions;

public class PgRowSetMappingTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private static final List<String> SORTED_NAMES = List.of("Andrew", "John", "Paul", "Peter", "Steven");

    private static final String SELECT_NAMES_SQL = "select firstname from folks order by firstname asc";

    private static final String SELECT_NAME_SQL = "select firstname from folks where firstname = $1";

    private static final Function<Row, String> TO_NAME = row -> row.getString(0);

    private static final Function<Row, Tuple> TO_TUPLE = row -> Tuple.of(row.getString(0));

    public static PostgreSQLContainer<?> container = new PostgreSQLContainer<>();

    private Vertx vertx;

    private Pool pool;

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

        PgConnectOptions options = new PgConnectOptions()
                .setPort(container.getMappedPort(5432))
                .setHost(container.getContainerIpAddress())
                .setDatabase(container.getDatabaseName())
                .setUser(container.getUsername())
                .setPassword(container.getPassword());

        pool = Pool.pool(vertx, options, new PoolOptions());

        pool.query("drop table if exists folks").execute().await().atMost(TIMEOUT);
        pool.query("create table folks (firstname varchar(255) not null unique)").execute().await().atMost(TIMEOUT);
        pool.preparedQuery("insert into folks (firstname) values ($1)")
                .executeBatch(SORTED_NAMES.stream().map(Tuple::of).toList()).await().atMost(TIMEOUT);
    }

    @AfterEach
    public void tearDown() {
        pool.close().await().atMost(TIMEOUT);
        vertx.close().await().atMost(TIMEOUT);
    }

    @Test
    public void mappedQuery() {
        assertNames(pool.query(SELECT_NAMES_SQL).mapping(TO_NAME).execute().await().atMost(TIMEOUT));
    }

    @Test
    public void mappedPreparedQuery() {
        assertNames(pool.preparedQuery(SELECT_NAMES_SQL).mapping(TO_NAME).execute().await().atMost(TIMEOUT));
    }

    @Test
    public void stream() {
        RowSet<Row> rows = pool.query(SELECT_NAMES_SQL).execute().await().atMost(TIMEOUT);
        RowSet<String> names = pool.query(SELECT_NAMES_SQL).mapping(TO_NAME).execute().await().atMost(TIMEOUT);

        assertThat(rows.stream().map(TO_NAME)).containsExactlyElementsOf(SORTED_NAMES);
        assertThat(names.stream()).containsExactlyElementsOf(SORTED_NAMES);
    }

    @Test
    public void mappedToVertxGenTypeQuery() {
        assertTuples(pool.query(SELECT_NAMES_SQL).mapping(TO_TUPLE).execute().await().atMost(TIMEOUT));
        assertTuples(pool.preparedQuery(SELECT_NAMES_SQL).mapping(TO_TUPLE).execute().await().atMost(TIMEOUT));
    }

    @Test
    public void preparedQueryBatch() {
        List<Tuple> batch = List.of(Tuple.of("John"), Tuple.of("Paul"));
        RowSet<Row> rows = pool.preparedQuery(SELECT_NAME_SQL).executeBatch(batch).await().atMost(TIMEOUT);
        RowSet<String> names = pool.preparedQuery(SELECT_NAME_SQL).mapping(TO_NAME).executeBatch(batch).await()
                .atMost(TIMEOUT);

        assertThat(rows).extracting(TO_NAME).containsExactly("John");
        assertThat(rows.next()).extracting(TO_NAME).containsExactly("Paul");
        assertThat(names).containsExactly("John");
        assertThat(names.next()).containsExactly("Paul");
    }

    @Test
    public void queriesOnConnection() {
        pool.withConnection(conn -> conn.query(SELECT_NAMES_SQL).execute()
                .invoke(PgRowSetMappingTest::assertRows)
                .chain(() -> conn.preparedQuery(SELECT_NAMES_SQL).execute())
                .invoke(PgRowSetMappingTest::assertRows)
                .chain(() -> conn.query(SELECT_NAMES_SQL).mapping(TO_NAME).execute())
                .invoke(PgRowSetMappingTest::assertNames)
                .chain(() -> conn.preparedQuery(SELECT_NAMES_SQL).mapping(TO_NAME).execute())
                .invoke(PgRowSetMappingTest::assertNames))
                .await().atMost(TIMEOUT);
    }

    @Test
    public void cursorRead() {
        SqlConnection conn = pool.getConnection().await().atMost(TIMEOUT);
        try {
            Transaction tx = conn.begin().await().atMost(TIMEOUT);
            Cursor cursor = conn.prepare(SELECT_NAMES_SQL).await().atMost(TIMEOUT).cursor();
            try {
                assertRows(cursor.read(SORTED_NAMES.size()).await().atMost(TIMEOUT));
            } finally {
                cursor.close().await().atMost(TIMEOUT);
            }
            tx.commit().await().atMost(TIMEOUT);
        } finally {
            conn.close().await().atMost(TIMEOUT);
        }
    }

    private static void assertRows(RowSet<Row> rows) {
        assertThat(rows).extracting(TO_NAME).containsExactlyElementsOf(SORTED_NAMES);
    }

    private static void assertTuples(RowSet<Tuple> tuples) {
        assertThat(tuples).allSatisfy(tuple -> assertThat(tuple).isExactlyInstanceOf(Tuple.class))
                .extracting(tuple -> tuple.getString(0)).containsExactlyElementsOf(SORTED_NAMES);
        assertThat(tuples.stream().map(tuple -> tuple.getString(0))).containsExactlyElementsOf(SORTED_NAMES);
        assertThat(tuples.toMulti().map(tuple -> tuple.getString(0)).collect().asList().await().atMost(TIMEOUT))
                .containsExactlyElementsOf(SORTED_NAMES);
    }

    private static void assertNames(RowSet<String> names) {
        assertThat(names).containsExactlyElementsOf(SORTED_NAMES);
    }
}
