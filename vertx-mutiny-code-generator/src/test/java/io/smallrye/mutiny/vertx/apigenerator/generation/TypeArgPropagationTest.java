package io.smallrye.mutiny.vertx.apigenerator.generation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import io.smallrye.mutiny.vertx.apigenerator.MutinyGenerator;
import io.smallrye.mutiny.vertx.apigenerator.tests.Env;

/**
 * Checks, by running the generated code, that the {@code TypeArg} given to a returned or handled shim matches the
 * type arguments of that shim, whether they are Vert.x Gen types, class type variables or method type variables.
 */
public class TypeArgPropagationTest {

    private static Env env;
    private static Class<?> checks;

    @BeforeAll
    static void generate() {
        env = new Env()
                .addJavaCode("org.acme", "Item", """
                        package org.acme;

                        import io.vertx.codegen.annotations.GenIgnore;
                        import io.vertx.codegen.annotations.VertxGen;

                        @VertxGen
                        public interface Item {
                            String name();

                            @GenIgnore
                            static Item create(String name) {
                                return () -> name;
                            }
                        }
                        """)
                .addJavaCode("org.acme", "Box", """
                        package org.acme;

                        import java.util.stream.Stream;

                        import io.vertx.codegen.annotations.GenIgnore;
                        import io.vertx.codegen.annotations.VertxGen;
                        import io.vertx.core.Future;
                        import io.vertx.core.Handler;

                        @VertxGen
                        public interface Box<T> {
                            T value();

                            <V> V property(Class<V> type);

                            <T> T other(Class<T> type);

                            <U> Pair<T, U> zip(U other);

                            void consume(Handler<Box<T>> handler);

                            <T> void consumeOther(Class<T> type, Handler<Box<T>> handler);

                            static <T> void consumeStatic(Class<T> type, Handler<Box<T>> handler) {
                                handler.handle(Box.of(type.cast("static")));
                            }

                            Future<T> future();

                            Future<Box<T>> futureBox();

                            Pair<String, Box<T>> nested();

                            static <T> Future<T> futureStatic(Class<T> type) {
                                return Future.succeededFuture(type.cast("static"));
                            }

                            @GenIgnore(GenIgnore.PERMITTED_TYPE)
                            default Stream<T> stream() {
                                return Stream.of(value());
                            }

                            @GenIgnore
                            static <T> Box<T> of(T value) {
                                return new Box<T>() {
                                    public T value() {
                                        return value;
                                    }

                                    public <V> V property(Class<V> type) {
                                        return type.cast("property");
                                    }

                                    public <U> U other(Class<U> type) {
                                        return type.cast("other");
                                    }

                                    public <U> Pair<T, U> zip(U other) {
                                        return Pair.of(value, other);
                                    }

                                    public void consume(Handler<Box<T>> handler) {
                                        handler.handle(this);
                                    }

                                    public <U> void consumeOther(Class<U> type, Handler<Box<U>> handler) {
                                        handler.handle(Box.of(type.cast("other")));
                                    }

                                    public Future<T> future() {
                                        return Future.succeededFuture(value);
                                    }

                                    public Future<Box<T>> futureBox() {
                                        return Future.succeededFuture(this);
                                    }

                                    public Pair<String, Box<T>> nested() {
                                        return Pair.of("nested", this);
                                    }
                                };
                            }
                        }
                        """)
                .addJavaCode("org.acme", "Pair", """
                        package org.acme;

                        import io.vertx.codegen.annotations.GenIgnore;
                        import io.vertx.codegen.annotations.VertxGen;

                        @VertxGen
                        public interface Pair<K, V> {
                            K key();

                            V value();

                            @GenIgnore
                            static <K, V> Pair<K, V> of(K key, V value) {
                                return new Pair<K, V>() {
                                    public K key() {
                                        return key;
                                    }

                                    public V value() {
                                        return value;
                                    }
                                };
                            }
                        }
                        """)
                .addJavaCode("org.acme", "Query", """
                        package org.acme;

                        import java.util.function.Function;
                        import java.util.function.Supplier;

                        import io.vertx.codegen.annotations.GenIgnore;
                        import io.vertx.codegen.annotations.VertxGen;

                        @VertxGen
                        public interface Query<T> {
                            T execute();

                            <U> Query<Box<U>> mapping(Function<Item, U> mapper);

                            @GenIgnore
                            static Query<Box<Item>> of(String name) {
                                return new Query<Box<Item>>() {
                                    public Box<Item> execute() {
                                        return Box.of(Item.create(name));
                                    }

                                    public <U> Query<Box<U>> mapping(Function<Item, U> mapper) {
                                        return new Query<Box<U>>() {
                                            public Box<U> execute() {
                                                return Box.of(mapper.apply(Item.create(name)));
                                            }

                                            public <W> Query<Box<W>> mapping(Function<Item, W> other) {
                                                throw new UnsupportedOperationException();
                                            }
                                        };
                                    }
                                };
                            }
                        }
                        """)
                .addJavaCode("org.acme", "Client", """
                        package org.acme;

                        import java.util.stream.Stream;

                        import io.vertx.codegen.annotations.GenIgnore;
                        import io.vertx.codegen.annotations.VertxGen;
                        import io.vertx.core.Future;
                        import io.vertx.core.Handler;

                        @VertxGen
                        public interface Client {
                            Query<Box<Item>> query(String name);

                            Query<Box<Box<Item>>> deep(String name);

                            @GenIgnore(GenIgnore.PERMITTED_TYPE)
                            Stream<Item> items(String name);

                            Future<Box<Item>> fetch(String name);

                            Pair<String, Item> pair(String name);

                            void consume(String name, Handler<Box<Item>> handler);

                            static Query<Box<Item>> staticQuery(String name) {
                                return Query.of(name);
                            }

                            @GenIgnore
                            static Client create() {
                                return new Client() {
                                    public Query<Box<Item>> query(String name) {
                                        return Query.of(name);
                                    }

                                    public Query<Box<Box<Item>>> deep(String name) {
                                        return Query.of(name).mapping(Box::of);
                                    }

                                    public Stream<Item> items(String name) {
                                        return Stream.of(Item.create(name));
                                    }

                                    public Future<Box<Item>> fetch(String name) {
                                        return Future.succeededFuture(Box.of(Item.create(name)));
                                    }

                                    public Pair<String, Item> pair(String name) {
                                        return Pair.of(name, Item.create(name));
                                    }

                                    public void consume(String name, Handler<Box<Item>> handler) {
                                        handler.handle(Box.of(Item.create(name)));
                                    }
                                };
                            }
                        }
                        """)
                .addModuleGen("org.acme", "test");

        MutinyGenerator generator = new MutinyGenerator(env.root());
        env.addOutputs(generator.generate());
        env.addJavaCode("org.acme", "Checks", """
                package org.acme;

                import java.time.Duration;
                import java.util.concurrent.atomic.AtomicReference;

                public class Checks {
                    private static final Duration TIMEOUT = Duration.ofSeconds(5);

                    private static org.acme.mutiny.Client client() {
                        return new org.acme.mutiny.Client(Client.create());
                    }

                    public static Object mappedValue() {
                        return client().query("a").mapping(item -> item.name().toUpperCase()).execute().value();
                    }

                    public static Object mappedToShimValue() {
                        return client().query("a").mapping(item -> item).execute().value();
                    }

                    public static Object property() {
                        return client().query("a").execute().property(String.class);
                    }

                    public static Object shadowingProperty() {
                        return client().query("a").execute().other(String.class);
                    }

                    public static Object pairKey() {
                        return client().pair("a").key();
                    }

                    public static Object pairValue() {
                        return client().pair("a").value();
                    }

                    public static Object streamedValue() {
                        return client().query("a").execute().stream().findFirst().orElseThrow();
                    }

                    public static Object deepValue() {
                        return client().deep("a").execute().value().value();
                    }

                    public static Object zippedKey() {
                        return client().query("a").execute().zip("b").key();
                    }

                    public static Object zippedValue() {
                        return client().query("a").execute().zip("b").value();
                    }

                    public static Object streamedItem() {
                        return client().items("a").findFirst().orElseThrow();
                    }

                    public static Object staticQueryValue() {
                        org.acme.mutiny.Box<org.acme.mutiny.Item> box = org.acme.mutiny.Client.staticQuery("a").execute();
                        return box.value();
                    }

                    public static Object fetchedValue() {
                        org.acme.mutiny.Box<org.acme.mutiny.Item> box = client().fetch("a").await().atMost(TIMEOUT);
                        return box.value();
                    }

                    public static Object handledValue() {
                        AtomicReference<Object> value = new AtomicReference<>();
                        client().consume("a", box -> value.set(box.value()));
                        return value.get();
                    }

                    public static Object handledBoxValue() {
                        AtomicReference<Object> value = new AtomicReference<>();
                        client().query("a").execute().consume(box -> value.set(box.value()));
                        return value.get();
                    }

                    public static Object handledShadowingValue() {
                        AtomicReference<Object> value = new AtomicReference<>();
                        client().query("a").execute().consumeOther(String.class, box -> value.set(box.value()));
                        return value.get();
                    }

                    public static Object handledStaticValue() {
                        AtomicReference<Object> value = new AtomicReference<>();
                        org.acme.mutiny.Box.consumeStatic(String.class, box -> value.set(box.value()));
                        return value.get();
                    }

                    public static Object futureValue() {
                        return client().query("a").execute().future().await().atMost(TIMEOUT);
                    }

                    public static Object futureBoxValue() {
                        return client().query("a").execute().futureBox().await().atMost(TIMEOUT).value();
                    }

                    public static Object nestedBoxValue() {
                        return client().query("a").execute().nested().value().value();
                    }

                    public static Object futureStaticValue() {
                        return org.acme.mutiny.Box.futureStatic(String.class).await().atMost(TIMEOUT);
                    }
                }
                """);
        env.compile();
        checks = env.getClass("org.acme.Checks");
    }

    @Test
    void returnedShimWithMethodTypeVariableArgument() {
        assertThat(check("mappedValue")).isEqualTo("A");
        assertThat(check("mappedToShimValue")).isInstanceOf(mutinyItem());
    }

    @Test
    void returnedMethodTypeVariable() {
        assertThat(check("property")).isEqualTo("property");
    }

    @Test
    void methodTypeVariableShadowingClassTypeVariable() {
        assertThat(check("shadowingProperty")).isEqualTo("other");
    }

    @Test
    void classTypeVariablesMatchedByName() {
        assertThat(check("pairKey")).isEqualTo("a");
        assertThat(check("pairValue")).isInstanceOf(mutinyItem());
    }

    @Test
    void streamOfClassTypeVariable() {
        assertThat(check("streamedValue")).isInstanceOf(mutinyItem());
    }

    @Test
    void returnedShimNestedThreeLevelsDeep() {
        assertThat(check("deepValue")).isInstanceOf(mutinyItem());
    }

    @Test
    void genericMethodReturningShimWithClassTypeVariable() {
        assertThat(check("zippedKey")).isInstanceOf(mutinyItem());
        assertThat(check("zippedValue")).isEqualTo("b");
    }

    @Test
    void streamOfVertxGenType() {
        assertThat(check("streamedItem")).isInstanceOf(mutinyItem());
    }

    @Test
    void staticMethodReturningShimWithVertxGenTypeArgument() {
        assertThat(check("staticQueryValue")).isInstanceOf(mutinyItem());
    }

    @Test
    void uniOfShimWithVertxGenTypeArgument() {
        assertThat(check("fetchedValue")).isInstanceOf(mutinyItem());
    }

    @Test
    void handlerOfShimWithVertxGenTypeArgument() {
        assertThat(check("handledValue")).isInstanceOf(mutinyItem());
    }

    @Test
    void handlerOfShimWithClassTypeVariableArgument() {
        assertThat(check("handledBoxValue")).isInstanceOf(mutinyItem());
    }

    @Test
    void handlerOfShimWithShadowingMethodTypeVariable() {
        assertThat(check("handledShadowingValue")).isEqualTo("other");
    }

    @Test
    void handlerOfShimInStaticMethod() {
        assertThat(check("handledStaticValue")).isEqualTo("static");
    }

    @Test
    void uniOfClassTypeVariable() {
        assertThat(check("futureValue")).isInstanceOf(mutinyItem());
    }

    @Test
    void uniOfShimWithClassTypeVariableArgument() {
        assertThat(check("futureBoxValue")).isInstanceOf(mutinyItem());
    }

    @Test
    void returnedShimWithNestedClassTypeVariableArgument() {
        assertThat(check("nestedBoxValue")).isInstanceOf(mutinyItem());
    }

    @Test
    void uniOfMethodTypeVariableInStaticMethod() {
        assertThat(check("futureStaticValue")).isEqualTo("static");
    }

    private static Object check(String name) {
        return env.invoke(checks, name);
    }

    private static Class<?> mutinyItem() {
        return env.getClass("org.acme.mutiny.Item");
    }
}
