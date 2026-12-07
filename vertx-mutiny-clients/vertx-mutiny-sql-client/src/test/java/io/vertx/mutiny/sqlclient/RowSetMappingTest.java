package io.vertx.mutiny.sqlclient;

import static java.util.stream.Collectors.toList;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

public abstract class RowSetMappingTest extends SqlClientHelperTestBase {

    private static final String SELECT_NAMES_SQL = "select firstname from folks order by firstname asc";

    private static final List<String> SORTED_NAMES = NAMES.stream().sorted().collect(toList());

    private static final Function<Row, String> TO_NAME = row -> row.getString(0);

    /**
     * @return a query selecting the {@code firstname} column of the {@code folks} rows matching the first parameter
     */
    protected abstract String selectNameByParameterSql();

    @Test
    public void mappedQuery() {
        assertNames(pool.query(SELECT_NAMES_SQL).mapping(TO_NAME).executeAndAwait());
    }

    @Test
    public void mappedPreparedQuery() {
        assertNames(pool.preparedQuery(SELECT_NAMES_SQL).mapping(TO_NAME).executeAndAwait());
    }

    @Test
    public void stream() {
        RowSet<Row> rows = pool.query(SELECT_NAMES_SQL).executeAndAwait();
        RowSet<String> names = pool.query(SELECT_NAMES_SQL).mapping(TO_NAME).executeAndAwait();

        assertThat(rows.stream().map(TO_NAME)).containsExactlyElementsOf(SORTED_NAMES);
        assertThat(names.stream()).containsExactlyElementsOf(SORTED_NAMES);
    }

    @Test
    public void mappedToMutinyRowQuery() {
        RowSet<Row> rows = pool.query(SELECT_NAMES_SQL).mapping(Function.identity()).executeAndAwait();

        assertRows(rows);
    }

    @Test
    public void preparedQueryBatch() {
        List<Tuple> batch = List.of(Tuple.of("John"), Tuple.of("Paul"));
        RowSet<Row> rows = pool.preparedQuery(selectNameByParameterSql()).executeBatchAndAwait(batch);
        RowSet<String> names = pool.preparedQuery(selectNameByParameterSql()).mapping(TO_NAME).executeBatchAndAwait(batch);

        assertThat(rows).extracting(TO_NAME).containsExactly("John");
        assertThat(rows.next()).extracting(TO_NAME).containsExactly("Paul");
        assertThat(names).containsExactly("John");
        assertThat(names.next()).containsExactly("Paul");
    }

    @Test
    public void queriesOnConnection() {
        pool.withConnection(conn -> conn.query(SELECT_NAMES_SQL).execute()
                .invoke(RowSetMappingTest::assertRows)
                .chain(() -> conn.preparedQuery(SELECT_NAMES_SQL).execute())
                .invoke(RowSetMappingTest::assertRows)
                .chain(() -> conn.query(SELECT_NAMES_SQL).mapping(TO_NAME).execute())
                .invoke(RowSetMappingTest::assertNames)
                .chain(() -> conn.preparedQuery(SELECT_NAMES_SQL).mapping(TO_NAME).execute())
                .invoke(RowSetMappingTest::assertNames))
                .await().atMost(Duration.ofSeconds(5));
    }

    @Test
    public void cursorRead() {
        SqlConnection conn = pool.getConnectionAndAwait();
        try {
            Transaction tx = conn.beginAndAwait();
            Cursor cursor = conn.prepareAndAwait(SELECT_NAMES_SQL).cursor();
            try {
                assertRows(cursor.readAndAwait(NAMES.size()));
            } finally {
                cursor.closeAndAwait();
            }
            tx.commitAndAwait();
        } finally {
            conn.closeAndAwait();
        }
    }

    private static void assertRows(RowSet<Row> rows) {
        assertThat(rows).extracting(TO_NAME).containsExactlyElementsOf(SORTED_NAMES);
    }

    private static void assertNames(RowSet<String> names) {
        assertThat(names).containsExactlyElementsOf(SORTED_NAMES);
    }
}
