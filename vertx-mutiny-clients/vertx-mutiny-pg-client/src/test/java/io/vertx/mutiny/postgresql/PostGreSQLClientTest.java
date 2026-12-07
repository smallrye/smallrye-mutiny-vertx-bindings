package io.vertx.mutiny.postgresql;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.tuples.Tuple2;
import io.vertx.mutiny.pgclient.PgBuilder;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.Row;
import io.vertx.mutiny.sqlclient.RowSet;
import io.vertx.pgclient.PgConnectOptions;
import io.vertx.sqlclient.PoolOptions;

public class PostGreSQLClientTest extends PGTestBase {

    @Test
    public void testMutinyAPI() {
        PgConnectOptions options = new PgConnectOptions()
                .setPort(container.getMappedPort(5432))
                .setHost(container.getContainerIpAddress())
                .setDatabase(container.getDatabaseName())
                .setUser(container.getUsername())
                .setPassword(container.getPassword());

        Pool client = Pool.pool(vertx, options, new PoolOptions().setMaxSize(5));
        var join = client.query("SELECT 1").executeAndAwait();
        assertThat(join).isNotNull();
        assertThat(join.size()).isEqualTo(1);
    }

    @Test
    public void testPoolBuilder() {
        PgConnectOptions options = new PgConnectOptions()
                .setPort(container.getMappedPort(5432))
                .setHost(container.getContainerIpAddress())
                .setDatabase(container.getDatabaseName())
                .setUser(container.getUsername())
                .setPassword(container.getPassword());

        Pool pool = PgBuilder.pool()
                .with(new PoolOptions().setMaxSize(5))
                .connectingTo(options)
                .using(vertx)
                .build();
        try {
            RowSet<Row> rows = pool.query("SELECT 1").executeAndAwait();
            assertThat(rows.iterator().next().getInteger(0)).isEqualTo(1);
        } finally {
            pool.closeAndAwait();
        }
    }

    @Test
    public void testSequence() {
        PgConnectOptions options = new PgConnectOptions()
                .setPort(container.getMappedPort(5432))
                .setHost(container.getContainerIpAddress())
                .setDatabase(container.getDatabaseName())
                .setUser(container.getUsername())
                .setPassword(container.getPassword());

        Pool client = Pool.pool(vertx, options, new PoolOptions().setMaxSize(5));

        Uni<Tuple2<RowSet<Row>, RowSet<Row>>> uni = client.getConnection()
                .flatMap(c -> Uni.combine().all().unis(c.preparedQuery("SELECT 1").execute(),
                        c.preparedQuery("SELECT 1").execute()).asTuple());

        Tuple2<RowSet<Row>, RowSet<Row>> results = uni.await().indefinitely();
        assertThat(results).isNotNull();
        assertThat(results.size()).isEqualTo(2);
        assertThat(results.getItem1()).isNotNull();
        assertThat(results.getItem2()).isNotNull();
    }

    @Test
    public void testTransaction() {
        PgConnectOptions options = new PgConnectOptions()
                .setPort(container.getMappedPort(5432))
                .setHost(container.getContainerIpAddress())
                .setDatabase(container.getDatabaseName())
                .setUser(container.getUsername())
                .setPassword(container.getPassword());
        Pool client = Pool.pool(vertx, options, new PoolOptions().setMaxSize(5));

        Uni<Void> uni = client
                .getConnection()
                .flatMap(c -> c.begin()
                        .flatMap(tx -> c
                                .query("SELECT 1").execute()
                                .call(() -> c.query("SELECT").execute())
                                .onItem().transformToUni(results -> tx.commit())
                                .onFailure().recoverWithUni(t -> tx.rollback())));

        Void v = uni.await().indefinitely();
        assertThat(v).isNull();
    }
}
