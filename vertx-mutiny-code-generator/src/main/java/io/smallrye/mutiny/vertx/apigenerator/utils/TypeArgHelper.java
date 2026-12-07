package io.smallrye.mutiny.vertx.apigenerator.utils;

import java.util.List;
import java.util.Optional;

import com.github.javaparser.resolution.types.ResolvedType;
import com.palantir.javapoet.CodeBlock;
import com.palantir.javapoet.TypeName;

import io.smallrye.mutiny.vertx.TypeArg;
import io.smallrye.mutiny.vertx.apigenerator.analysis.ShimClass;
import io.smallrye.mutiny.vertx.apigenerator.analysis.ShimField;
import io.smallrye.mutiny.vertx.apigenerator.collection.VertxGenClass;
import io.smallrye.mutiny.vertx.apigenerator.collection.VertxGenMethod;
import io.smallrye.mutiny.vertx.apigenerator.shims.DelegateShimModule;
import io.smallrye.mutiny.vertx.apigenerator.types.JavaType;
import io.smallrye.mutiny.vertx.apigenerator.types.TypeDescriber;

/**
 * Builds the {@link TypeArg} expressions converting bare instances of a type into shims, from the code of a shim method.
 * <ul>
 * <li>A type variable of the shim class, unless shadowed by a method type parameter or in a static method, uses the
 * {@code __typeArg_n} field matched by name.</li>
 * <li>A Vert.x Gen type is wrapped with its {@code newInstance} method, which receives the type args of the type
 * arguments of that type, built the same way.</li>
 * <li>Anything else, including a type variable of the method, is passed as is ({@link TypeArg#unknown()}).</li>
 * </ul>
 */
public interface TypeArgHelper {

    static CodeBlock typeArgFor(ShimClass shim, VertxGenMethod method, ResolvedType type) {
        return typeArgFor(shim, method, type, 0);
    }

    static CodeBlock typeArgsOf(ShimClass shim, VertxGenMethod method, ResolvedType type) {
        return typeArgsOf(shim, method, type, 0);
    }

    static boolean needsConversion(ShimClass shim, VertxGenMethod method, ResolvedType type) {
        return shim.isVertxGen(type) || typeArgField(shim, method, type).isPresent();
    }

    static Optional<String> typeArgField(ShimClass shim, VertxGenMethod method, ResolvedType type) {
        if (!type.isTypeVariable() || method.isStatic()) {
            return Optional.empty();
        }

        String name = type.asTypeParameter().getName();
        if (method.getTypeParameters().stream().anyMatch(parameter -> parameter.getName().equals(name))) {
            return Optional.empty();
        }

        return shim.getFields().stream()
                .filter(field -> field instanceof DelegateShimModule.TypeVarField)
                .filter(field -> field.getType().asClassOrInterfaceType().getTypeArguments()
                        .map(arguments -> arguments.get(0).asString().equals(name))
                        .orElse(false))
                .map(ShimField::getName)
                .findFirst();
    }

    private static CodeBlock typeArgFor(ShimClass shim, VertxGenMethod method, ResolvedType type, int depth) {
        Optional<String> field = typeArgField(shim, method, type);
        if (field.isPresent()) {
            return CodeBlock.of("$L", field.get());
        }
        if (!shim.isVertxGen(type)) {
            return CodeBlock.of("$T.unknown()", TypeArg.class);
        }

        VertxGenClass gen = shim.getVertxGen(type);
        // Each nesting level needs its own lambda parameter name
        String o = depth == 0 ? "o" : "o" + (depth + 1);
        CodeBlock typeArgs = TypeUtils.isParameterizedType(type)
                ? CodeBlock.of(", $L", typeArgsOf(shim, method, type, depth + 1))
                : CodeBlock.of("");

        return CodeBlock.of("""
                new $T(
                    $L -> $T.newInstance(($T)$L$L),
                    $L -> $L.getDelegate()
                )
                """,
                typeArgTypeName(shim, type),
                o, JavaType.of(gen.getShimClassName()).toTypeName(),
                JavaType.of(type.asReferenceType().getQualifiedName()).toTypeName(), o, typeArgs,
                o, o);
    }

    private static CodeBlock typeArgsOf(ShimClass shim, VertxGenMethod method, ResolvedType type, int depth) {
        List<CodeBlock> typeArgs = TypeUtils.getTypeParameters(type).stream()
                .map(parameter -> typeArgFor(shim, method, parameter, depth))
                .toList();
        return CodeBlock.join(typeArgs, ", ");
    }

    private static TypeName typeArgTypeName(ShimClass shim, ResolvedType type) {
        return JavaType.of(TypeArg.class.getName() + "<" + TypeDescriber.safeDescribeType(shim.convert(type)) + ">")
                .toTypeName();
    }
}
